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
import io.github.jihu1130.flowchat.domain.read.dto.UnreadChangedEvent;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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
     * 메시지가 수정·삭제된 뒤: 그 메시지를 아직 안 읽은 참여자 → 그 방의 새 안 읽은 수·멘션 수.
     * 이미 읽은 사람과 보낸 사람은 수가 그대로라 빠짐. 참여자 수와 상관없이 쿼리 3번
     */
    public Map<String, UnreadChangedEvent> unreadAfterChange(Long roomId, Long messageId, Long senderId,
                                                             Collection<String> participantUsernames) {
        if (participantUsernames.isEmpty()) {
            return Map.of();
        }
        List<String> affected = readStatusRepository.findUsernamesNotRead(roomId, messageId, senderId, participantUsernames);
        if (affected.isEmpty()) {
            return Map.of();
        }
        Map<String, Long> unread = toCounts(readStatusRepository.countUnreadByMember(roomId, affected));
        Map<String, Long> mentions = toCounts(readStatusRepository.countUnreadMentionsByMember(roomId, affected));
        Map<String, UnreadChangedEvent> result = new HashMap<>();
        for (String username : affected) {
            result.put(username, UnreadChangedEvent.of(roomId,
                    unread.getOrDefault(username, 0L), mentions.getOrDefault(username, 0L)));
        }
        return result;
    }

    private static Map<String, Long> toCounts(List<Object[]> rows) {
        Map<String, Long> counts = new HashMap<>();
        for (Object[] row : rows) {
            counts.put((String) row[0], (Long) row[1]);
        }
        return counts;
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
        if (room.isDirect()) {
            return Stream.of(room.getMemberA().getId(), room.getMemberB().getId())
                    .map(id -> new ReadPosition(roomId, id, read.getOrDefault(id, 0L)))
                    .toList();
        }
        // 참여 전 메시지는 볼 수 없으므로 "안 읽은 사람"으로 세지 않게, 적어도 참여한 위치부터
        return roomMemberRepository.findByRoomIdWithMember(roomId).stream()
                .map(rm -> new ReadPosition(roomId, rm.getMember().getId(),
                        Math.max(read.getOrDefault(rm.getMember().getId(), 0L), rm.getHistoryStartId())))
                .toList();
    }

    /** 방금 들어온 사람들의 읽음 위치 → 방을 보고 있는 화면의 "안 읽은 사람 수"가 옛 메시지에서 늘지 않게 */
    public List<ReadPosition> readPositions(Long roomId, Collection<String> usernames) {
        Set<Long> ids = roomMemberRepository.findByRoomIdWithMember(roomId).stream()
                .filter(rm -> usernames.contains(rm.getMember().getUsername()))
                .map(rm -> rm.getMember().getId())
                .collect(Collectors.toSet());
        return readPositions(roomId).stream().filter(p -> ids.contains(p.memberId())).toList();
    }

    private Member findMember(String username) {
        return memberRepository.findByUsername(username)
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + username));
    }
}
