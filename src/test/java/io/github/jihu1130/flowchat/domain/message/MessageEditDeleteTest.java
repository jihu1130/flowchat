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
        roomId = chatRoomService.create(RoomCreateRequest.publicRoom("방"), "alice").room().id();
        chatRoomService.join(roomId, "bob");
        chatRoomService.join(roomId, "carol");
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
    @DisplayName("모두에게서 삭제: 내용은 DB에서도 지워지고, 목록에서 아예 빠져 누구에게도 안 보인다")
    void delete_wipesContentAndDisappears() {
        MessageResponse m = send("alice", roomId, "비밀번호는 1234");
        send("alice", roomId, "남는 메시지");

        MessageResponse deleted = chatMessageService.delete("alice", roomId, m.id());

        assertThat(deleted.deleted()).isTrue();
        assertThat(deleted.content()).isEmpty();
        assertThat(chatMessageRepository.findById(m.id()).orElseThrow().getContent()).isEmpty();
        assertThat(chatMessageService.findByRoom(roomId, null, 50, "alice"))
                .extracting(MessageResponse::content).containsExactly("남는 메시지");
        assertThat(chatMessageService.findByRoom(roomId, null, 50, "bob"))
                .extracting(MessageResponse::content).containsExactly("남는 메시지");
    }

    // ---------- 나에게서 삭제 ----------

    @Test
    @DisplayName("나에게서 삭제: 남의 메시지도 숨길 수 있고, 내 화면에서만 사라진다")
    void hideForMe_onlyForMe() {
        MessageResponse fromAlice = send("alice", roomId, "앨리스가 보냄");
        MessageResponse fromBob = send("bob", roomId, "밥이 보냄");

        chatMessageService.hideForMe("bob", roomId, fromAlice.id()); // 남의 메시지
        chatMessageService.hideForMe("bob", roomId, fromBob.id());   // 내 메시지
        chatMessageService.hideForMe("bob", roomId, fromBob.id());   // 두 번 숨겨도 그대로 성공

        assertThat(chatMessageService.findByRoom(roomId, null, 50, "bob")).isEmpty();
        assertThat(chatMessageService.findByRoom(roomId, null, 50, "alice"))
                .extracting(MessageResponse::content).containsExactly("앨리스가 보냄", "밥이 보냄");
        assertThat(chatMessageRepository.findById(fromAlice.id()).orElseThrow().isDeleted()).isFalse();
    }

    @Test
    @DisplayName("나에게서 삭제한 메시지는 내 안 읽은 수에서 빠지고, 페이지를 넘겨도 나오지 않는다")
    void hideForMe_unreadAndPaging() {
        MessageResponse m1 = send("alice", roomId, "1");
        MessageResponse m2 = send("alice", roomId, "2");
        send("alice", roomId, "3");
        assertThat(readStatusService.unreadCounts("bob")).containsEntry(roomId, 3L);

        chatMessageService.hideForMe("bob", roomId, m2.id());

        assertThat(readStatusService.unreadCounts("bob")).containsEntry(roomId, 2L);
        assertThat(readStatusService.unreadCounts("carol")).containsEntry(roomId, 3L);
        // 최신 1개 → 그 이전 1개: 숨긴 2는 건너뛰고 1이 나옴
        var latest = chatMessageService.findByRoom(roomId, null, 1, "bob");
        assertThat(chatMessageService.findByRoom(roomId, latest.get(0).id(), 1, "bob"))
                .extracting(MessageResponse::id).containsExactly(m1.id());
    }

    @Test
    @DisplayName("나에게서 삭제한 메시지도 보낸 사람이 수정하면 다시 보인다 (안 읽은 수에도 다시 들어감)")
    void hideForMe_revealedOnEdit() {
        MessageResponse m = send("alice", roomId, "처음 글");
        chatMessageService.hideForMe("bob", roomId, m.id());
        chatMessageService.hideForMe("carol", roomId, m.id());
        assertThat(chatMessageService.findByRoom(roomId, null, 50, "bob")).isEmpty();
        assertThat(readStatusService.unreadCounts("bob")).doesNotContainKey(roomId);

        chatMessageService.edit("alice", roomId, m.id(), "고친 글");

        assertThat(chatMessageService.findByRoom(roomId, null, 50, "bob"))
                .extracting(MessageResponse::content).containsExactly("고친 글");
        assertThat(chatMessageService.findByRoom(roomId, null, 50, "carol")).hasSize(1);
        assertThat(readStatusService.unreadCounts("bob")).containsEntry(roomId, 1L);

        // 다시 숨길 수도 있음
        chatMessageService.hideForMe("bob", roomId, m.id());
        assertThat(chatMessageService.findByRoom(roomId, null, 50, "bob")).isEmpty();
    }

    @Test
    @DisplayName("API: 나에게서 삭제 204, 남의 1:1 방 메시지는 404, 방을 지우면 숨김 기록도 같이 지워진다")
    void hideForMe_api() throws Exception {
        MessageResponse m = send("alice", roomId, "공개 방 메시지");
        mvc.perform(delete("/api/rooms/" + roomId + "/messages/" + m.id() + "/for-me").with(user("bob")))
                .andExpect(status().isNoContent());

        friendService.sendRequest("alice", "bob");
        friendService.accept("bob", friendService.requests("bob").received().get(0).requestId());
        Long directId = chatRoomService.openDirect("alice", memberService.getMe("bob").id()).forMe().id();
        MessageResponse secret = send("alice", directId, "비밀");
        mvc.perform(delete("/api/rooms/" + directId + "/messages/" + secret.id() + "/for-me").with(user("carol")))
                .andExpect(status().isNotFound());

        chatRoomService.delete(roomId, "alice"); // 숨김 기록이 메시지를 참조해도 방 삭제가 실패하지 않음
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
        Long otherRoom = chatRoomService.create(new RoomCreateRequest("다른방"), "alice").room().id();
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
