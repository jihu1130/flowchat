package io.github.jihu1130.flowchat.domain.read;

import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import io.github.jihu1130.flowchat.domain.message.dto.ChatSendRequest;
import io.github.jihu1130.flowchat.domain.message.dto.MessageResponse;
import io.github.jihu1130.flowchat.domain.message.service.ChatMessageService;
import io.github.jihu1130.flowchat.domain.read.dto.ReadPosition;
import io.github.jihu1130.flowchat.domain.read.repository.RoomReadStatusRepository;
import io.github.jihu1130.flowchat.domain.read.service.ReadStatusService;
import io.github.jihu1130.flowchat.domain.room.dto.RoomCreateRequest;
import io.github.jihu1130.flowchat.domain.room.dto.RoomResponse;
import io.github.jihu1130.flowchat.domain.room.service.ChatRoomService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.util.NoSuchElementException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class ReadStatusServiceTest {

    @Autowired ReadStatusService readStatusService;
    @Autowired ChatRoomService chatRoomService;
    @Autowired ChatMessageService chatMessageService;
    @Autowired MemberService memberService;
    @Autowired RoomReadStatusRepository readStatusRepository;

    Long roomA;
    Long roomB;

    @BeforeEach
    void setUp() {
        memberService.signup(new SignupRequest("alice", "앨리스", "password123"));
        memberService.signup(new SignupRequest("bob", "밥", "password123"));
        roomA = chatRoomService.create(RoomCreateRequest.publicRoom("A방"), "alice").room().id();
        roomB = chatRoomService.create(RoomCreateRequest.publicRoom("B방"), "alice").room().id();
        chatRoomService.join(roomA, "bob");
        chatRoomService.join(roomB, "bob");
    }

    private MessageResponse send(String user, Long roomId, String text) {
        return chatMessageService.send(user, new ChatSendRequest(roomId, text));
    }

    @Test
    @DisplayName("남이 보낸 메시지만 방별로 안 읽은 수에 들어간다")
    void unreadCounts_othersOnly() {
        send("bob", roomA, "1");
        send("bob", roomA, "2");
        send("alice", roomA, "내 메시지");
        send("bob", roomB, "3");

        assertThat(readStatusService.unreadCounts("alice")).containsEntry(roomA, 2L).containsEntry(roomB, 1L);
        assertThat(readStatusService.unreadCounts("bob")).containsEntry(roomA, 1L).doesNotContainKey(roomB);
    }

    @Test
    @DisplayName("읽음 처리하면 그 메시지까지는 안 읽은 수에서 빠진다")
    void markRead() {
        MessageResponse m1 = send("bob", roomA, "1");
        send("bob", roomA, "2");
        send("bob", roomA, "3");

        readStatusService.markRead("alice", roomA, m1.id());
        assertThat(readStatusService.unreadCounts("alice")).containsEntry(roomA, 2L);

        MessageResponse last = send("bob", roomA, "4");
        readStatusService.markRead("alice", roomA, last.id());
        assertThat(readStatusService.unreadCounts("alice")).doesNotContainKey(roomA);
    }

    @Test
    @DisplayName("읽은 위치는 뒤로 가지 않는다 (늦게 도착한 예전 요청 무시)")
    void markRead_onlyForward() {
        MessageResponse m1 = send("bob", roomA, "1");
        MessageResponse m2 = send("bob", roomA, "2");

        readStatusService.markRead("alice", roomA, m2.id());
        readStatusService.markRead("alice", roomA, m1.id()); // 예전 위치

        assertThat(readStatusService.unreadCounts("alice")).doesNotContainKey(roomA);
    }

    @Test
    @DisplayName("방 목록 조회 시 회원 기준 unreadCount가 채워진다")
    void roomList_includesUnread() {
        send("bob", roomA, "1");

        assertThat(chatRoomService.findAll("alice"))
                .filteredOn(r -> r.id().equals(roomA))
                .extracting(RoomResponse::unreadCount).containsExactly(1L);
        assertThat(chatRoomService.findAll("alice"))
                .filteredOn(r -> r.id().equals(roomB))
                .extracting(RoomResponse::unreadCount).containsExactly(0L);
    }

    @Test
    @DisplayName("방을 삭제하면 읽음 기록도 함께 삭제된다")
    void deleteRoom_removesReadStatus() {
        MessageResponse m = send("bob", roomA, "1");
        readStatusService.markRead("bob", roomA, m.id());
        readStatusService.markRead("alice", roomA, m.id());

        chatRoomService.delete(roomA, "alice");

        assertThat(readStatusRepository.findAll()).noneMatch(s -> s.getRoom().getId().equals(roomA));
    }

    @Test
    @DisplayName("없는 방이나 잘못된 messageId는 거부")
    void markRead_invalid() {
        assertThatThrownBy(() -> readStatusService.markRead("alice", 9999L, 1L))
                .isInstanceOf(NoSuchElementException.class);
        assertThatThrownBy(() -> readStatusService.markRead("alice", roomA, -1L))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("읽음 위치: 참여자 모두 나오고(안 읽었으면 0), 읽으면 앞으로만 이동한 위치를 돌려준다")
    void readPositions() {
        MessageResponse m1 = send("alice", roomA, "1");
        MessageResponse m2 = send("alice", roomA, "2");

        assertThat(readStatusService.readPositions(roomA))
                .extracting(ReadPosition::lastReadMessageId).containsOnly(0L);

        assertThat(readStatusService.markRead("bob", roomA, m2.id()).lastReadMessageId()).isEqualTo(m2.id());
        assertThat(readStatusService.markRead("bob", roomA, m1.id()).lastReadMessageId()).isEqualTo(m2.id()); // 뒤로 안 감

        Long bobId = memberService.getMe("bob").id();
        assertThat(readStatusService.readPositions(roomA))
                .hasSize(2)
                .filteredOn(p -> p.memberId().equals(bobId)).singleElement()
                .satisfies(p -> assertThat(p.lastReadMessageId()).isEqualTo(m2.id()));
    }
}
