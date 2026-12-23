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

import io.github.jihu1130.flowchat.domain.read.dto.ReadPosition;

import java.util.HashMap;
import java.util.List;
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

    /** 방별로 나를 멘션한 안 읽은 메시지 수 (없는 방은 빠짐) */
    public Map<Long, Long> unreadMentionCounts(String username) {
        Member member = findMember(username);
        Map<Long, Long> result = new HashMap<>();
        for (Object[] row : readStatusRepository.countUnreadMentionsByRoom(member.getId())) {
            result.put((Long) row[0], (Long) row[1]);
        }
        return result;
    }

    /**
     * messageId까지 읽음 처리. 처음이면 기록을 만들고, 있으면 앞으로만 이동.
     * @throws NoSuchElementException 없는 방
     */
    @Transactional
    public ReadPosition markRead(String username, Long roomId, Long messageId) {
        if (messageId == null || messageId < 0) {
            throw new IllegalArgumentException("messageId가 올바르지 않습니다");
        }
        Member member = findMember(username);
        ChatRoom room = chatRoomRepository.findById(roomId)
                .filter(r -> r.isDirect() ? r.isDirectParticipant(member.getId()) // 참여하지 않은 방은 없는 방처럼
                        : roomMemberRepository.existsByRoomIdAndMemberId(r.getId(), member.getId()))
                .orElseThrow(() -> new NoSuchElementException("채팅방을 찾을 수 없습니다: " + roomId));

        RoomReadStatus status = readStatusRepository.findByMemberIdAndRoomId(member.getId(), roomId)
                .map(s -> { s.readUpTo(messageId); return s; })
                .orElseGet(() -> readStatusRepository.save(RoomReadStatus.create(member, room, messageId)));
        return new ReadPosition(roomId, member.getId(), status.getLastReadMessageId());
    }

    /**
     * 방 참여자 모두의 읽음 위치 (아직 안 읽은 사람은 0). 방 접근 권한은 컨트롤러에서 먼저 확인.
     * 프론트는 이걸로 내 메시지 옆 "읽음"(1:1) / 안 읽은 사람 수(단체방)를 그림
     */
    public List<ReadPosition> readPositions(Long roomId) {
        ChatRoom room = chatRoomRepository.findById(roomId)
                .orElseThrow(() -> new NoSuchElementException("채팅방을 찾을 수 없습니다: " + roomId));
        Map<Long, Long> read = new HashMap<>();
        readStatusRepository.findByRoomIdWithMember(roomId)
                .forEach(r -> read.put(r.getMember().getId(), r.getLastReadMessageId()));
        List<Long> participants = room.isDirect()
                ? List.of(room.getMemberA().getId(), room.getMemberB().getId())
                : roomMemberRepository.findByRoomIdWithMember(roomId).stream().map(rm -> rm.getMember().getId()).toList();
        return participants.stream()
                .map(id -> new ReadPosition(roomId, id, read.getOrDefault(id, 0L)))
                .toList();
    }

    private Member findMember(String username) {
        return memberRepository.findByUsername(username)
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + username));
    }
}
