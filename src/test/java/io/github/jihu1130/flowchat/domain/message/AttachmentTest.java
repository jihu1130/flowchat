package io.github.jihu1130.flowchat.domain.message;

import io.github.jihu1130.flowchat.domain.friend.service.FriendService;
import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import io.github.jihu1130.flowchat.domain.message.repository.ChatMessageRepository;
import io.github.jihu1130.flowchat.domain.room.dto.RoomCreateRequest;
import io.github.jihu1130.flowchat.domain.room.service.ChatRoomService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 사진·파일 메시지: 업로드, 내려받기, 권한, 수정/삭제 규칙 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AttachmentTest {

    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D, 1, 2, 3};

    @Autowired MockMvc mvc;
    @Autowired MemberService memberService;
    @Autowired FriendService friendService;
    @Autowired ChatRoomService chatRoomService;
    @Autowired ChatMessageRepository chatMessageRepository;

    Long publicRoomId;

    @BeforeEach
    void setUp() {
        memberService.signup(new SignupRequest("alice", "앨리스", "password123"));
        memberService.signup(new SignupRequest("bob", "밥", "password123"));
        memberService.signup(new SignupRequest("carol", "캐롤", "password123"));
        publicRoomId = chatRoomService.create(RoomCreateRequest.publicRoom("자유"), "alice").room().id();
        chatRoomService.join(publicRoomId, "bob");
        chatRoomService.join(publicRoomId, "carol");
    }

    private Long upload(String username, Long roomId, MockMultipartFile file) throws Exception {
        String body = mvc.perform(multipart("/api/rooms/" + roomId + "/messages/attachments").file(file).with(user(username)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return Long.valueOf(body.replaceAll(".*?\"id\":(\\d+).*", "$1"));
    }

    @Test
    @DisplayName("사진을 보내면 IMAGE 메시지가 되고, 방 사람은 화면에 바로 볼 수 있다 (inline)")
    void image_uploadAndView() throws Exception {
        mvc.perform(multipart("/api/rooms/" + publicRoomId + "/messages/attachments")
                        .file(new MockMultipartFile("file", "고양이.png", "image/png", PNG))
                        .param("content", "우리 고양이")
                        .with(user("alice")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.content").value("우리 고양이"))
                .andExpect(jsonPath("$.attachment.type").value("IMAGE"))
                .andExpect(jsonPath("$.attachment.name").value("고양이.png"))
                .andExpect(jsonPath("$.attachment.size").value(PNG.length))
                .andExpect(jsonPath("$.attachment.url").value(containsString("/attachment")));

        Long id = chatMessageRepository.findAll().stream().filter(m -> m.hasAttachment()).findFirst().orElseThrow().getId();
        mvc.perform(get("/api/rooms/" + publicRoomId + "/messages/" + id + "/attachment").with(user("bob")))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(header().string("Content-Disposition", containsString("inline")))
                .andExpect(content().bytes(PNG));
        // 메시지 목록에도 첨부 정보가 나온다
        mvc.perform(get("/api/rooms/" + publicRoomId + "/messages").with(user("bob")))
                .andExpect(jsonPath("$[0].attachment.type").value("IMAGE"));
    }

    @Test
    @DisplayName("이름이 .png여도 내용이 이미지가 아니면 FILE — 항상 다운로드로만 내려준다")
    void file_alwaysDownload() throws Exception {
        byte[] html = "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8);
        Long id = upload("alice", publicRoomId, new MockMultipartFile("file", "fake.png", "image/png", html));

        mvc.perform(get("/api/rooms/" + publicRoomId + "/messages/" + id + "/attachment").with(user("bob")))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_OCTET_STREAM))
                .andExpect(header().string("Content-Disposition", containsString("attachment")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
        mvc.perform(get("/api/rooms/" + publicRoomId + "/messages").with(user("bob")))
                .andExpect(jsonPath("$[0].attachment.type").value("FILE"));
    }

    @Test
    @DisplayName("남의 1:1 방에는 파일을 보낼 수도, 그 방 파일을 열 수도 없다 (404)")
    void directRoom_private() throws Exception {
        friendService.sendRequest("alice", "bob");
        friendService.accept("bob", friendService.requests("bob").received().get(0).requestId());
        Long bobId = memberService.getMe("bob").id();
        Long directId = chatRoomService.openDirect("alice", bobId).forMe().id();
        Long id = upload("alice", directId, new MockMultipartFile("file", "a.png", "image/png", PNG));

        mvc.perform(get("/api/rooms/" + directId + "/messages/" + id + "/attachment").with(user("bob")))
                .andExpect(status().isOk());
        mvc.perform(get("/api/rooms/" + directId + "/messages/" + id + "/attachment").with(user("carol")))
                .andExpect(status().isNotFound());
        mvc.perform(multipart("/api/rooms/" + directId + "/messages/attachments")
                        .file(new MockMultipartFile("file", "a.png", "image/png", PNG)).with(user("carol")))
                .andExpect(status().isNotFound());
        // 다른 방 주소로 우회해서 열기도 불가
        mvc.perform(get("/api/rooms/" + publicRoomId + "/messages/" + id + "/attachment").with(user("carol")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("파일 메시지는 수정할 수 없고, 삭제하면 파일도 더 이상 열리지 않는다")
    void editAndDelete() throws Exception {
        Long id = upload("alice", publicRoomId, new MockMultipartFile("file", "a.png", "image/png", PNG));

        mvc.perform(patch("/api/rooms/" + publicRoomId + "/messages/" + id).with(user("alice"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"바꿈\"}"))
                .andExpect(status().isBadRequest());

        mvc.perform(delete("/api/rooms/" + publicRoomId + "/messages/" + id).with(user("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted").value(true))
                .andExpect(jsonPath("$.attachment").doesNotExist());
        mvc.perform(get("/api/rooms/" + publicRoomId + "/messages/" + id + "/attachment").with(user("alice")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("빈 파일, 10MB 초과는 400")
    void invalidFiles() throws Exception {
        mvc.perform(multipart("/api/rooms/" + publicRoomId + "/messages/attachments")
                        .file(new MockMultipartFile("file", "empty.txt", "text/plain", new byte[0])).with(user("alice")))
                .andExpect(status().isBadRequest());
        mvc.perform(multipart("/api/rooms/" + publicRoomId + "/messages/attachments")
                        .file(new MockMultipartFile("file", "big.bin", "application/octet-stream", new byte[10 * 1024 * 1024 + 1]))
                        .with(user("alice")))
                .andExpect(status().isBadRequest());
    }
}
