package io.github.jihu1130.flowchat.domain.presence;

import io.github.jihu1130.flowchat.domain.presence.dto.OnlineMember;
import io.github.jihu1130.flowchat.domain.presence.dto.PresenceResponse;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 어떤 회원이 어떤 방을 보고 있는지 메모리에 기록.
 *
 * - 기록 단위는 "WebSocket 세션 + 구독 id" → 같은 회원이 탭을 여러 개 열어도 각각 기록
 * - 접속자 목록은 회원 기준으로 중복 제거 → 탭 2개여도 1명
 * - JOIN/LEAVE는 회원의 첫 탭이 들어올 때 / 마지막 탭이 나갈 때만 발생
 *
 * 서버 메모리에만 있으므로 서버를 재시작하면 비워지고(재접속 시 다시 채워짐),
 * 서버를 여러 대로 늘리면 Redis 등 공유 저장소가 필요함.
 */
@Component
public class PresenceRegistry {

    public static final String JOIN = "JOIN";
    public static final String LEAVE = "LEAVE";

    private record Subscription(Long roomId, OnlineMember member) {
    }

    /** key: sessionId + ":" + subscriptionId */
    private final Map<String, Subscription> subscriptions = new HashMap<>();
    /** 방별 변경 버전 */
    private final Map<Long, Long> versions = new HashMap<>();

    /** 방 구독 시작. 접속자 목록이 바뀌었으면(이 회원의 첫 탭) JOIN 알림 반환 */
    public synchronized Optional<PresenceResponse> join(String sessionId, String subscriptionId,
                                                        Long roomId, OnlineMember member) {
        boolean wasOnline = isOnline(roomId, member.id());
        subscriptions.put(key(sessionId, subscriptionId), new Subscription(roomId, member));
        if (wasOnline) {
            return Optional.empty();
        }
        return Optional.of(changed(roomId, JOIN, member));
    }

    /** 방 구독 해제. 이 회원의 마지막 탭이었으면 LEAVE 알림 반환 */
    public synchronized Optional<PresenceResponse> leave(String sessionId, String subscriptionId) {
        Subscription removed = subscriptions.remove(key(sessionId, subscriptionId));
        if (removed == null) {
            return Optional.empty(); // 방 구독이 아니었던 구독(방 목록 등)
        }
        return leftIfLast(removed);
    }

    /** WebSocket 연결 끊김(탭 닫기, 네트워크 끊김). 이 세션의 모든 방 구독 정리 */
    public synchronized List<PresenceResponse> disconnect(String sessionId) {
        String prefix = sessionId + ":";
        List<Subscription> removed = new ArrayList<>();
        subscriptions.entrySet().removeIf(e -> {
            if (e.getKey().startsWith(prefix)) {
                removed.add(e.getValue());
                return true;
            }
            return false;
        });

        List<PresenceResponse> events = new ArrayList<>();
        Set<String> handled = new HashSet<>();
        for (Subscription s : removed) {
            if (handled.add(s.roomId() + ":" + s.member().id())) { // 같은 방을 여러 번 구독했어도 한 번만
                leftIfLast(s).ifPresent(events::add);
            }
        }
        return events;
    }

    /** 현재 접속자 (REST 조회용) */
    public synchronized PresenceResponse snapshot(Long roomId) {
        return new PresenceResponse(roomId, versions.getOrDefault(roomId, 0L), members(roomId), null, null);
    }

    private Optional<PresenceResponse> leftIfLast(Subscription s) {
        if (isOnline(s.roomId(), s.member().id())) {
            return Optional.empty(); // 다른 탭이 아직 남아 있음
        }
        return Optional.of(changed(s.roomId(), LEAVE, s.member()));
    }

    private PresenceResponse changed(Long roomId, String event, OnlineMember member) {
        long version = versions.merge(roomId, 1L, Long::sum);
        return new PresenceResponse(roomId, version, members(roomId), event, member);
    }

    private boolean isOnline(Long roomId, Long memberId) {
        return subscriptions.values().stream()
                .anyMatch(s -> s.roomId().equals(roomId) && s.member().id().equals(memberId));
    }

    /** 방 접속자 (회원 기준 중복 제거, 닉네임 순) */
    private List<OnlineMember> members(Long roomId) {
        Map<Long, OnlineMember> unique = new LinkedHashMap<>();
        subscriptions.values().stream()
                .filter(s -> s.roomId().equals(roomId))
                .forEach(s -> unique.putIfAbsent(s.member().id(), s.member()));
        return unique.values().stream()
                .sorted(Comparator.comparing(OnlineMember::nickname).thenComparing(OnlineMember::id))
                .toList();
    }

    private static String key(String sessionId, String subscriptionId) {
        return sessionId + ":" + subscriptionId;
    }
}
