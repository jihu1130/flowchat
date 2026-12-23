package io.github.jihu1130.flowchat.domain.message;

import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import io.github.jihu1130.flowchat.domain.message.dto.ChatSendRequest;
import io.github.jihu1130.flowchat.domain.message.dto.MessageResponse;
import io.github.jihu1130.flowchat.domain.message.service.ChatMessageService;
import io.github.jihu1130.flowchat.domain.room.dto.RoomCreateRequest;
import io.github.jihu1130.flowchat.domain.room.service.ChatRoomService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.NoSuchElementException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class ChatMessageServiceTest {

    @Autowired ChatMessageService chatMessageService;
    @Autowired ChatRoomService chatRoomService;
    @Autowired MemberService memberService;

    Long roomId;

    @BeforeEach
    void setUp() {
        memberService.signup(new SignupRequest("alice", "앨리스", "password123"));
        memberService.signup(new SignupRequest("bob", "밥", "password123"));
        roomId = chatRoomService.create(new RoomCreateRequest("테스트방"), "alice").room().id();
    }

    @Test
    @DisplayName("메시지를 보내면 보낸 사람 id/닉네임과 함께 저장된다")
    void send() {
        MessageResponse saved = chatMessageService.send("alice", new ChatSendRequest(roomId, "  안녕하세요  "));

        assertThat(saved.id()).isNotNull();
        assertThat(saved.roomId()).isEqualTo(roomId);
        assertThat(saved.senderId()).isEqualTo(memberService.getMe("alice").id());
        assertThat(saved.sender()).isEqualTo("앨리스");
        assertThat(saved.content()).isEqualTo("안녕하세요"); // 앞뒤 공백 제거
        assertThat(saved.sentAt()).isNotNull();
    }

    @Test
    @DisplayName("방의 메시지는 보낸 순서대로 조회된다")
    void findByRoom_inOrder() {
        chatMessageService.send("alice", new ChatSendRequest(roomId, "1"));
        chatMessageService.send("bob", new ChatSendRequest(roomId, "2"));
        chatMessageService.send("alice", new ChatSendRequest(roomId, "3"));

        List<MessageResponse> list = chatMessageService.findByRoom(roomId);

        assertThat(list).extracting(MessageResponse::content).containsExactly("1", "2", "3");
        assertThat(list).extracting(MessageResponse::sender).containsExactly("앨리스", "밥", "앨리스");
    }

    @Test
    @DisplayName("페이징: 처음엔 최신 N개, before로 그 이전 N개를 오래된 순으로 가져온다")
    void findByRoom_paging() {
        for (int i = 1; i <= 7; i++) {
            chatMessageService.send("alice", new ChatSendRequest(roomId, "m" + i));
        }

        List<MessageResponse> latest = chatMessageService.findByRoom(roomId, null, 3);
        assertThat(latest).extracting(MessageResponse::content).containsExactly("m5", "m6", "m7");

        List<MessageResponse> older = chatMessageService.findByRoom(roomId, latest.get(0).id(), 3);
        assertThat(older).extracting(MessageResponse::content).containsExactly("m2", "m3", "m4");

        // 마지막 페이지: 남은 1개만 → size보다 적으면 더 이전 메시지가 없다는 뜻
        List<MessageResponse> last = chatMessageService.findByRoom(roomId, older.get(0).id(), 3);
        assertThat(last).extracting(MessageResponse::content).containsExactly("m1");

        assertThat(chatMessageService.findByRoom(roomId, last.get(0).id(), 3)).isEmpty();
    }

    @Test
    @DisplayName("페이징: size는 1~100만 허용")
    void findByRoom_invalidSize() {
        assertThatThrownBy(() -> chatMessageService.findByRoom(roomId, null, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> chatMessageService.findByRoom(roomId, null, 101))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("빈 메시지는 보낼 수 없다")
    void send_blank() {
        assertThatThrownBy(() -> chatMessageService.send("alice", new ChatSendRequest(roomId, "   ")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("빈 메시지는 보낼 수 없습니다");
        assertThatThrownBy(() -> chatMessageService.send("alice", new ChatSendRequest(roomId, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("1000자를 넘는 메시지는 보낼 수 없다")
    void send_tooLong() {
        assertThat(chatMessageService.send("alice", new ChatSendRequest(roomId, "a".repeat(1000)))).isNotNull();

        assertThatThrownBy(() -> chatMessageService.send("alice", new ChatSendRequest(roomId, "a".repeat(1001))))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("없는 방에 보내거나 조회하면 NoSuchElementException")
    void unknownRoom() {
        assertThatThrownBy(() -> chatMessageService.send("alice", new ChatSendRequest(9999L, "안녕")))
                .isInstanceOf(NoSuchElementException.class);
        assertThatThrownBy(() -> chatMessageService.findByRoom(9999L))
                .isInstanceOf(NoSuchElementException.class);
    }
}
