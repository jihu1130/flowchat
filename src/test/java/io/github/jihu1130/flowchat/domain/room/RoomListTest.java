package io.github.jihu1130.flowchat.domain.room;

import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import io.github.jihu1130.flowchat.domain.message.dto.ChatSendRequest;
import io.github.jihu1130.flowchat.domain.message.dto.LastMessage;
import io.github.jihu1130.flowchat.domain.message.dto.LastMessageChangedEvent;
import io.github.jihu1130.flowchat.domain.message.service.ChatMessageService;
import io.github.jihu1130.flowchat.domain.message.service.LastMessageService;
import io.github.jihu1130.flowchat.domain.room.controller.ChatRoomApiController;
import io.github.jihu1130.flowchat.domain.room.dto.RoomCreateRequest;
import io.github.jihu1130.flowchat.domain.room.dto.RoomEvent;
import io.github.jihu1130.flowchat.domain.room.dto.RoomResponse;
import io.github.jihu1130.flowchat.domain.room.service.ChatRoomService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 방 목록의 마지막 메시지·최근 대화 순, 방장 넘기기 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class RoomListTest {

    @Autowired MockMvc mvc;
    @Autowired ChatRoomService chatRoomService;
    @Autowired ChatMessageService chatMessageService;
    @Autowired LastMessageService lastMessageService;
    @Autowired MemberService memberService;
    @MockitoBean SimpMessagingTemplate messagingTemplate;

    Long older;
    Long newer;
    Long bobId;

    @BeforeEach
    void setUp() {
        for (String name : new String[]{"alice", "bob", "carol"}) {
            memberService.signup(new SignupRequest(name, name, "password123"));
        }
        bobId = memberService.getMe("bob").id();
        older = room("먼저 만든 방");
        newer = room("나중 만든 방");
    }

    private Long room(String name) {
        Long id = chatRoomService.create(RoomCreateRequest.publicRoom(name), "alice").room().id();
        chatRoomService.join(id, "bob");
        return id;
    }

    private Long send(Long room, String from, String text) {
        return chatMessageService.send(from, new ChatSendRequest(room, text)).id();
    }

    private LastMessage lastSeenBy(String username, Long room) {
        return chatRoomService.findAll(username).stream().filter(r -> r.id().equals(room)).findFirst().orElseThrow().lastMessage();
    }

    @Test
    @DisplayName("메시지가 없으면 만든 순, 새 메시지가 오면 그 방이 맨 위로")
    void recentFirst() {
        assertThat(chatRoomService.findAll("bob")).extracting(RoomResponse::id).containsExactly(newer, older);
        assertThat(lastSeenBy("bob", older)).isNull();

        send(older, "alice", "안녕");

        assertThat(chatRoomService.findAll("bob")).extracting(RoomResponse::id).containsExactly(older, newer);
        assertThat(lastSeenBy("bob", older).preview()).isEqualTo("안녕");
        assertThat(lastSeenBy("bob", older).sender()).isEqualTo("alice");
    }

    @Test
    @DisplayName("미리보기: 줄바꿈은 공백, 100자까지(이모지를 반으로 자르지 않음), 파일은 종류만")
    void preview() {
        send(older, "alice", "첫 줄\n\n둘째 줄");
        assertThat(lastSeenBy("bob", older).preview()).isEqualTo("첫 줄 둘째 줄");
        send(older, "alice", "😀".repeat(150));
        assertThat(lastSeenBy("bob", older).preview()).isEqualTo("😀".repeat(100));

        chatMessageService.sendAttachment("alice", older, new MockMultipartFile("file", "a.txt", "text/plain", "x".getBytes()), null);
        assertThat(lastSeenBy("bob", older).preview()).isEmpty();
        assertThat(lastSeenBy("bob", older).attachmentType()).isEqualTo("FILE");
    }

    @Test
    @DisplayName("삭제된 메시지와 내가 '나에게서 삭제'한 메시지는 건너뛴다")
    void skipsInvisible() {
        send(older, "alice", "1");
        Long two = send(older, "alice", "2");
        Long three = send(older, "alice", "3");

        chatMessageService.hideForMe("bob", older, three);
        assertThat(lastSeenBy("bob", older).preview()).isEqualTo("2");
        assertThat(lastSeenBy("alice", older).preview()).isEqualTo("3");

        chatMessageService.delete("alice", older, two);
        assertThat(lastSeenBy("bob", older).preview()).isEqualTo("1");
    }

    @Test
    @DisplayName("수정·삭제 알림: 마지막 메시지가 바뀌면 모두에게, 숨긴 사람에게는 그 사람 기준 값, 예전 메시지면 보내지 않음")
    void afterChange() {
        Long one = send(older, "alice", "1");
        send(older, "alice", "2");
        List<String> all = List.of("alice", "bob");
        assertThat(lastMessageService.afterChange(older, one, all)).isEmpty();

        Long three = send(older, "alice", "3");
        chatMessageService.hideForMe("bob", older, three);
        assertThat(lastMessageService.afterChange(older, three, all).get("alice").lastMessage().preview()).isEqualTo("3");
        assertThat(lastMessageService.afterChange(older, three, all).get("bob").lastMessage().preview()).isEqualTo("2");
    }

    @Test
    @DisplayName("API: 마지막 메시지를 삭제하면 LAST_MESSAGE_CHANGED, 나에게서 삭제는 나에게만")
    void events() throws Exception {
        Long one = send(older, "alice", "1");
        mvc.perform(delete("/api/rooms/" + older + "/messages/" + one + "/for-me").with(user("bob"))).andExpect(status().isNoContent());
        LastMessageChangedEvent none = LastMessageChangedEvent.of(older, null);
        verify(messagingTemplate).convertAndSendToUser("bob", ChatRoomApiController.USER_ROOM_QUEUE, none);
        verify(messagingTemplate, never()).convertAndSendToUser(eq("alice"), any(), any());

        mvc.perform(delete("/api/rooms/" + older + "/messages/" + one).with(user("alice"))).andExpect(status().isOk());
        verify(messagingTemplate).convertAndSendToUser("alice", ChatRoomApiController.USER_ROOM_QUEUE, none);
    }

    // ---------- 방장 넘기기 ----------

    private ResultActions changeOwner(String by, Long to) throws Exception {
        return mvc.perform(put("/api/rooms/" + older + "/owner").with(user(by))
                .contentType(MediaType.APPLICATION_JSON).content("{\"memberId\":" + to + "}"));
    }

    @Test
    @DisplayName("방장 넘기기: 방장만, 참여자에게만. 넘기면 모두에게 MEMBERS_CHANGED")
    void changeOwner() throws Exception {
        Long aliceId = memberService.getMe("alice").id();
        changeOwner("bob", bobId).andExpect(status().isForbidden());
        changeOwner("alice", aliceId).andExpect(status().isBadRequest());
        changeOwner("alice", memberService.getMe("carol").id()).andExpect(status().isNotFound());
        mvc.perform(put("/api/rooms/" + older + "/owner").with(user("alice"))
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());

        changeOwner("alice", bobId).andExpect(status().isOk()).andExpect(jsonPath("$.ownerId").value(bobId));

        RoomEvent event = RoomEvent.membersChanged(older, 2, bobId);
        verify(messagingTemplate).convertAndSendToUser("alice", ChatRoomApiController.USER_ROOM_QUEUE, event);
        verify(messagingTemplate).convertAndSendToUser("bob", ChatRoomApiController.USER_ROOM_QUEUE, event);
        changeOwner("alice", bobId).andExpect(status().isForbidden()); // 이제 방장이 아님
    }
}
