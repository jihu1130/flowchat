package io.github.jihu1130.flowchat.domain.presence;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 온라인 여부: 앱(채팅 화면)을 어디서든 하나라도 열어 WebSocket이 연결돼 있으면 온라인.
 * 어느 방을 보고 있는지와는 무관. 탭 여러 개는 한 사람으로 셈 (마지막 탭을 닫아야 오프라인).
 * 메모리에만 기록 (서버를 다시 켜면 다시 연결된 사람부터 온라인).
 */
@Component
public class OnlineRegistry {

    /** username → 열려 있는 WebSocket 세션 id들 */
    private final Map<String, Set<String>> sessionsByUser = new ConcurrentHashMap<>();
    /** sessionId → username (연결이 끊길 때 누구였는지 찾기) */
    private final Map<String, String> userBySession = new ConcurrentHashMap<>();

    /** @return 이 연결로 오프라인 → 온라인이 됐으면 true (첫 탭) */
    public synchronized boolean connect(String sessionId, String username) {
        if (sessionId == null || username == null || userBySession.containsKey(sessionId)) {
            return false;
        }
        userBySession.put(sessionId, username);
        Set<String> sessions = sessionsByUser.computeIfAbsent(username, k -> ConcurrentHashMap.newKeySet());
        sessions.add(sessionId);
        return sessions.size() == 1;
    }

    /** @return 이 연결이 끊겨 온라인 → 오프라인이 된 사람 (마지막 탭) */
    public synchronized Optional<String> disconnect(String sessionId) {
        String username = sessionId == null ? null : userBySession.remove(sessionId);
        if (username == null) {
            return Optional.empty();
        }
        Set<String> sessions = sessionsByUser.get(username);
        if (sessions != null) {
            sessions.remove(sessionId);
            if (sessions.isEmpty()) {
                sessionsByUser.remove(username);
                return Optional.of(username);
            }
        }
        return Optional.empty();
    }

    public boolean isOnline(String username) {
        return username != null && sessionsByUser.containsKey(username);
    }
}
