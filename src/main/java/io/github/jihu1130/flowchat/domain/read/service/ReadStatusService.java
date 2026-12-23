package io.github.jihu1130.flowchat.domain.read.service;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.read.entity.RoomReadStatus;
import io.github.jihu1130.flowchat.domain.read.repository.RoomReadStatusRepository;
import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import io.github.jihu1130.flowchat.domain.room.repository.ChatRoomRepository;
import io.github.jihu1130.flowchat.domain.room.repository.RoomMemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;
import java.util.NoSuchElementException;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReadStatusService {

    private final RoomReadStatusRepository readStatusRepository;
    private final ChatRoomRepository chatRoomRepository;
    private final MemberRepository memberRepository;
    private final RoomMemberRepository roomMemberRepository;

    /** 방 id → 안 읽은 메시지 수 (0인 방은 맵에 없음) */
    public Map<Long, Long> unreadCounts(String username) {
        Member member = findMember(username);
        Map<Long, Long> result = new HashMap<>();
        for (Object[] row : readStatusRepository.countUnreadByRoom(member.getId())) {
            result.put((Long) row[0], (Long) row[1]);
        }
        return result;
    }

    /**
     * messageId까지 읽음 처리. 처음이면 기록을 만들고, 있으면 앞으로만 이동.
     * @throws NoSuchElementException 없는 방
     */
    @Transactional
    public void markRead(String username, Long roomId, Long messageId) {
        if (messageId == null || messageId < 0) {
            throw new IllegalArgumentException("messageId가 올바르지 않습니다");
        }
        Member member = findMember(username);
        ChatRoom room = chatRoomRepository.findById(roomId)
                .filter(r -> r.isDirect() ? r.isDirectParticipant(member.getId()) // 참여하지 않은 방은 없는 방처럼
                        : roomMemberRepository.existsByRoomIdAndMemberId(r.getId(), member.getId()))
                .orElseThrow(() -> new NoSuchElementException("채팅방을 찾을 수 없습니다: " + roomId));

        readStatusRepository.findByMemberIdAndRoomId(member.getId(), roomId)
                .ifPresentOrElse(
                        status -> status.readUpTo(messageId),
                        () -> readStatusRepository.save(RoomReadStatus.create(member, room, messageId)));
    }

    private Member findMember(String username) {
        return memberRepository.findByUsername(username)
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + username));
    }
}
