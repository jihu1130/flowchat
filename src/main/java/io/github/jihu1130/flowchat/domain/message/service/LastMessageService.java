package io.github.jihu1130.flowchat.domain.message.service;

import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.message.dto.LastMessage;
import io.github.jihu1130.flowchat.domain.message.dto.LastMessageChangedEvent;
import io.github.jihu1130.flowchat.domain.message.repository.ChatMessageRepository;
import io.github.jihu1130.flowchat.domain.message.repository.HiddenMessageRepository;
import io.github.jihu1130.flowchat.domain.room.repository.RoomMemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 방 목록의 "마지막 메시지". 삭제된 메시지와 보는 사람이 "나에게서 삭제"한 메시지, 참여 전 대화는 건너뜀 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LastMessageService {

    private final ChatMessageRepository chatMessageRepository;
    private final HiddenMessageRepository hiddenMessageRepository;
    private final MemberRepository memberRepository;
    private final RoomMemberRepository roomMemberRepository;

    /** 방 id → viewer에게 보이는 마지막 메시지 (메시지가 없는 방은 빠짐). 방 수와 상관없이 쿼리 2번 */
    public Map<Long, LastMessage> lastMessages(Long viewerId, Collection<Long> roomIds) {
        if (roomIds.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = chatMessageRepository.findLastVisibleIds(roomIds, viewerId);
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, LastMessage> result = new HashMap<>();
        chatMessageRepository.findAllByIdWithSender(ids).forEach(m -> result.put(m.getRoom().getId(), LastMessage.from(m)));
        return result;
    }

    /**
     * messageId가 수정·삭제(또는 나에게서 삭제)된 뒤, 마지막 메시지가 달라졌을 수 있는 사람 → 알림.
     * 대부분은 방의 마지막 메시지가 같으므로 한 번만 조회하고,
     * 그 뒤쪽 메시지를 "나에게서 삭제"해 둔 사람과 그 메시지가 참여 전 대화인 사람만 따로 조회함
     */
    public Map<String, LastMessageChangedEvent> afterChange(Long roomId, Long messageId, Collection<String> usernames) {
        Map<String, Long> starts = new HashMap<>(); // 참여 전 대화가 있는 사람들
        roomMemberRepository.findHistoryStarts(roomId).forEach(row -> starts.put((String) row[0], (Long) row[1]));
        LastMessage shared = findLast(roomId, null, 0);
        long sharedId = shared == null ? 0 : shared.id();
        Set<String> hiders = new HashSet<>(
                hiddenMessageRepository.findUsernamesHidingFrom(roomId, Math.min(messageId, sharedId)));

        Map<String, LastMessageChangedEvent> result = new HashMap<>();
        for (String username : usernames) {
            long start = starts.getOrDefault(username, 0L);
            if (messageId <= start) {
                continue; // 이 사람에게는 보이지 않는 참여 전 메시지
            }
            if (hiders.contains(username) || (start > 0 && sharedId <= start)) {
                memberRepository.findByUsername(username).ifPresent(m ->
                        result.put(username, LastMessageChangedEvent.of(roomId, findLast(roomId, m.getId(), start))));
            } else if (messageId >= sharedId) { // 더 오래된 메시지가 바뀐 거면 마지막 메시지는 그대로
                result.put(username, LastMessageChangedEvent.of(roomId, shared));
            }
        }
        return result;
    }

    private LastMessage findLast(Long roomId, Long viewerId, long startId) {
        return chatMessageRepository.findLatest(roomId, viewerId, startId, PageRequest.of(0, 1)).stream()
                .findFirst().map(LastMessage::from).orElse(null);
    }
}
