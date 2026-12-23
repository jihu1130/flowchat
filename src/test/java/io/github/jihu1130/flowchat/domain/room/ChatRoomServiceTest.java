package io.github.jihu1130.flowchat.domain.room;

import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import io.github.jihu1130.flowchat.domain.message.dto.ChatSendRequest;
import io.github.jihu1130.flowchat.domain.message.repository.ChatMessageRepository;
import io.github.jihu1130.flowchat.domain.message.service.ChatMessageService;
import io.github.jihu1130.flowchat.domain.room.dto.RoomCreateRequest;
import io.github.jihu1130.flowchat.domain.room.dto.RoomResponse;
import io.github.jihu1130.flowchat.domain.room.repository.ChatRoomRepository;
import io.github.jihu1130.flowchat.domain.room.service.ChatRoomService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.NoSuchElementException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional
class ChatRoomServiceTest {

    @Autowired ChatRoomService chatRoomService;
    @Autowired ChatMessageService chatMessageService;
    @Autowired MemberService memberService;
    @Autowired ChatRoomRepository chatRoomRepository;
    @Autowired ChatMessageRepository chatMessageRepository;

    @BeforeEach
    void setUp() {
        memberService.signup(new SignupRequest("owner", "방장", "password123"));
        memberService.signup(new SignupRequest("guest", "손님", "password123"));
    }

    @Test
    @DisplayName("방을 만들면 만든 사람이 owner로 저장되고 이름 공백은 제거된다")
    void create() {
        RoomResponse room = chatRoomService.create(new RoomCreateRequest("  스터디  "), "owner").room();

        assertThat(room.id()).isNotNull();
        assertThat(room.name()).isEqualTo("스터디");
        assertThat(room.ownerId()).isEqualTo(memberService.getMe("owner").id());
    }

    @Test
    @DisplayName("방 목록은 최신순으로 정렬된다")
    void findAll_newestFirst() throws InterruptedException {
        chatRoomService.create(new RoomCreateRequest("첫번째"), "owner").room();
        Thread.sleep(5); // createdAt이 확실히 다르도록
        chatRoomService.create(new RoomCreateRequest("두번째"), "owner").room();

        List<String> names = chatRoomService.findAll("owner").stream().map(RoomResponse::name).toList();

        assertThat(names).containsExactly("두번째", "첫번째");
    }

    @Test
    @DisplayName("방장은 방을 삭제할 수 있고, 방의 메시지도 함께 삭제된다")
    void delete_byOwner() {
        RoomResponse room = chatRoomService.create(new RoomCreateRequest("지울방"), "owner").room();
        chatMessageService.send("owner", new ChatSendRequest(room.id(), "안녕"));
        chatMessageService.send("guest", new ChatSendRequest(room.id(), "반가워요"));

        chatRoomService.delete(room.id(), "owner");

        assertThat(chatRoomRepository.existsById(room.id())).isFalse();
        assertThat(chatMessageRepository.findAllByRoomIdWithSender(room.id())).isEmpty();
    }

    @Test
    @DisplayName("방장이 아니면 방을 삭제할 수 없다")
    void delete_byOtherMember() {
        RoomResponse room = chatRoomService.create(RoomCreateRequest.publicRoom("남의방"), "owner").room();
        chatRoomService.join(room.id(), "guest");

        assertThatThrownBy(() -> chatRoomService.delete(room.id(), "guest"))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("방장만 삭제할 수 있습니다");
        assertThat(chatRoomRepository.existsById(room.id())).isTrue();
    }

    @Test
    @DisplayName("없는 방을 삭제하면 NoSuchElementException")
    void delete_notFound() {
        assertThatThrownBy(() -> chatRoomService.delete(9999L, "owner"))
                .isInstanceOf(NoSuchElementException.class);
    }
}
