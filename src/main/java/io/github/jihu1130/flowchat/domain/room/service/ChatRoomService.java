package io.github.jihu1130.flowchat.domain.room.service;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.message.repository.ChatMessageRepository;
import io.github.jihu1130.flowchat.domain.read.repository.RoomReadStatusRepository;
import io.github.jihu1130.flowchat.domain.read.service.ReadStatusService;
import io.github.jihu1130.flowchat.domain.room.dto.RoomCreateRequest;
import io.github.jihu1130.flowchat.domain.room.dto.RoomResponse;
import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import io.github.jihu1130.flowchat.domain.room.repository.ChatRoomRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatRoomService {

    private final ChatRoomRepository chatRoomRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final MemberRepository memberRepository;
    private final RoomReadStatusRepository readStatusRepository;
    private final ReadStatusService readStatusService;

    /** 방 목록 (안 읽은 수 없이) */
    public List<RoomResponse> findAll() {
        return chatRoomRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(room -> RoomResponse.from(room))
                .toList();
    }

    /** 방 목록 + 이 회원 기준 방별 안 읽은 메시지 수 */
    public List<RoomResponse> findAll(String username) {
        Map<Long, Long> unread = readStatusService.unreadCounts(username);
        return chatRoomRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(room -> RoomResponse.from(room, unread.getOrDefault(room.getId(), 0L)))
                .toList();
    }

    @Transactional
    public RoomResponse create(RoomCreateRequest request, String username) {
        Member owner = findMember(username);
        ChatRoom room = ChatRoom.create(request.name().trim(), owner);
        return RoomResponse.from(chatRoomRepository.save(room));
    }

    /**
     * 방 삭제: 만든 사람만 가능. 방의 메시지도 함께 삭제.
     * @throws NoSuchElementException 없는 방 (404)
     * @throws AccessDeniedException  방장이 아님 (403)
     */
    @Transactional
    public void delete(Long roomId, String username) {
        ChatRoom room = chatRoomRepository.findById(roomId)
                .orElseThrow(() -> new NoSuchElementException("채팅방을 찾을 수 없습니다: " + roomId));
        Member member = findMember(username);

        if (!room.isOwnedBy(member)) {
            throw new AccessDeniedException("방을 만든 사람만 삭제할 수 있습니다");
        }

        // 메시지가 방을 참조(외래키)하므로 메시지를 먼저 지워야 함
        chatMessageRepository.deleteAllByRoomId(roomId);
        readStatusRepository.deleteAllByRoomId(roomId);
        chatRoomRepository.deleteById(roomId);
    }

    private Member findMember(String username) {
        return memberRepository.findByUsername(username)
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + username));
    }
}
