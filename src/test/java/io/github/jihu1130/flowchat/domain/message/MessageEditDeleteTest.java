package io.github.jihu1130.flowchat.domain.message;

import io.github.jihu1130.flowchat.domain.friend.service.FriendService;
import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import io.github.jihu1130.flowchat.domain.message.dto.ChatSendRequest;
import io.github.jihu1130.flowchat.domain.message.dto.MessageResponse;
import io.github.jihu1130.flowchat.domain.message.repository.ChatMessageRepository;
import io.github.jihu1130.flowchat.domain.message.service.ChatMessageService;
import io.github.jihu1130.flowchat.domain.read.service.ReadStatusService;
import io.github.jihu1130.flowchat.domain.room.dto.RoomCreateRequest;
import io.github.jihu1130.flowchat.domain.room.service.ChatRoomService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.NoSuchElementException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MessageEditDeleteTest {

    @Autowired MockMvc mvc;
    @Autowired ChatMessageService chatMessageService;
    @Autowired ChatMessageRepository chatMessageRepository;
    @Autowired ChatRoomService chatRoomService;
    @Autowired MemberService memberService;
    @Autowired FriendService friendService;
    @Autowired ReadStatusService readStatusService;

    Long roomId;

    @BeforeEach
    void setUp() {
        memberService.signup(new SignupRequest("alice", "앨리스", "password123"));
        memberService.signup(new SignupRequest("bob", "밥", "password123"));
        memberService.signup(new SignupRequest("carol", "캐롤", "password123"));
        roomId = chatRoomService.create(new RoomCreateRequest("방"), "alice").id();
    }

    private MessageResponse send(String user, Long room, String text) {
        return chatMessageService.send(user, new ChatSendRequest(room, text));
    }

    @Test
    @DisplayName("수정: 내용이 바뀌고 editedAt이 채워진다 (앞뒤 공백 제거)")
    void edit() {
        MessageResponse m = send("alice", roomId, "오타잇음");
        assertThat(m.editedAt()).isNull();

        MessageResponse edited = chatMessageService.edit("alice", roomId, m.id(), "  오타 있음  ");

        assertThat(edited.content()).isEqualTo("오타 있음");
        assertThat(edited.editedAt()).isNotNull();
        assertThat(edited.deleted()).isFalse();
        assertThat(chatMessageService.findByRoom(roomId)).extracting(MessageResponse::content).containsExactly("오타 있음");
    }

    @Test
    @DisplayName("삭제: deleted=true, 내용은 응답에서도 DB에서도 지워진다. 메시지 자리는 남는다")
    void delete_wipesContent() {
        MessageResponse m = send("alice", roomId, "비밀번호는 1234");

        MessageResponse deleted = chatMessageService.delete("alice", roomId, m.id());

        assertThat(deleted.deleted()).isTrue();
        assertThat(deleted.content()).isEmpty();
        assertThat(chatMessageRepository.findById(m.id()).orElseThrow().getContent()).isEmpty();
        assertThat(chatMessageService.findByRoom(roomId)).hasSize(1).first()
                .satisfies(r -> assertThat(r.deleted()).isTrue());
    }

    @Test
    @DisplayName("남의 메시지는 수정·삭제할 수 없다")
    void onlySender() {
        MessageResponse m = send("alice", roomId, "앨리스 메시지");

        assertThatThrownBy(() -> chatMessageService.edit("bob", roomId, m.id(), "바꿈"))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> chatMessageService.delete("bob", roomId, m.id()))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("삭제된 메시지는 수정 불가, 빈 내용/1000자 초과로 수정 불가")
    void edit_invalid() {
        MessageResponse m = send("alice", roomId, "원래");
        assertThatThrownBy(() -> chatMessageService.edit("alice", roomId, m.id(), "   "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> chatMessageService.edit("alice", roomId, m.id(), "a".repeat(1001)))
                .isInstanceOf(IllegalArgumentException.class);

        chatMessageService.delete("alice", roomId, m.id());
        assertThatThrownBy(() -> chatMessageService.edit("alice", roomId, m.id(), "되살리기"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("삭제된 메시지는 수정할 수 없습니다");
    }

    @Test
    @DisplayName("주소의 방과 메시지의 방이 다르면 404 (다른 방 메시지를 끼워 넣어 수정 방지)")
    void wrongRoom() {
        Long otherRoom = chatRoomService.create(new RoomCreateRequest("다른방"), "alice").id();
        MessageResponse m = send("alice", otherRoom, "다른 방 메시지");

        assertThatThrownBy(() -> chatMessageService.edit("alice", roomId, m.id(), "x"))
                .isInstanceOf(NoSuchElementException.class);
    }

    @Test
    @DisplayName("삭제된 메시지는 안 읽은 수에서 빠진다")
    void unread_excludesDeleted() {
        send("alice", roomId, "1");
        MessageResponse m2 = send("alice", roomId, "2");
        assertThat(readStatusService.unreadCounts("bob")).containsEntry(roomId, 2L);

        chatMessageService.delete("alice", roomId, m2.id());

        assertThat(readStatusService.unreadCounts("bob")).containsEntry(roomId, 1L);
    }

    @Test
    @DisplayName("API: 내 메시지 수정 200, 남의 메시지 403, 남의 1:1 방 메시지 404, 삭제 200")
    void api() throws Exception {
        MessageResponse mine = send("alice", roomId, "원래");

        mvc.perform(patch("/api/rooms/" + roomId + "/messages/" + mine.id()).with(user("alice"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"수정함\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value("수정함"))
                .andExpect(jsonPath("$.editedAt").isNotEmpty());

        mvc.perform(patch("/api/rooms/" + roomId + "/messages/" + mine.id()).with(user("bob"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"가로채기\"}"))
                .andExpect(status().isForbidden());

        // alice ↔ bob 1:1 방의 메시지를 carol이 건드리면 404
        friendService.sendRequest("alice", "bob");
        friendService.accept("bob", friendService.requests("bob").received().get(0).requestId());
        Long dm = chatRoomService.openDirect("alice", memberService.getMe("bob").id()).forMe().id();
        MessageResponse dmMsg = send("alice", dm, "둘만의 대화");
        mvc.perform(delete("/api/rooms/" + dm + "/messages/" + dmMsg.id()).with(user("carol")))
                .andExpect(status().isNotFound());

        mvc.perform(delete("/api/rooms/" + roomId + "/messages/" + mine.id()).with(user("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted").value(true))
                .andExpect(jsonPath("$.content").value(""));
    }
}
