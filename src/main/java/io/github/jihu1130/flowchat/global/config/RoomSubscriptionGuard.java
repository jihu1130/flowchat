package io.github.jihu1130.flowchat.global.config;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessageHeaders;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.user.SimpSession;
import org.springframework.messaging.simp.user.SimpUser;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 방에서 나가거나 내보내진 사람에게 그 방의 실시간 메시지가 더 가지 않게 막음.
 *
 * 구독 권한은 SUBSCRIBE 할 때만 검사하므로(StompAuthorizationInterceptor), 이미 열어 둔 구독은 남아 있음.
 * → 나가기/내보내기 때 그 사람의 WebSocket 세션들을 기록해 두고,
 *   서버 → 클라이언트로 나가는 /topic/rooms/{id}(/presence, /typing, /reads) 프레임을 버림.
 * 다시 참여해서 SUBSCRIBE가 허용되면 기록을 지움. 연결이 끊기면 그 세션 기록도 지움.
 */
@Component
@RequiredArgsConstructor
public class RoomSubscriptionGuard implements ChannelInterceptor {

    private static final Pattern ROOM_TOPIC = Pattern.compile("^/topic/rooms/(\\d+)(/.*)?$");

    // 브로커 설정이 이 빈을 쓰는 설정(WebSocketConfig)에 의존하므로, 순환을 피하려고 필요할 때 꺼내 씀
    private final ObjectProvider<SimpUserRegistry> userRegistry;

    /** sessionId → 끊은 방 id들 */
    private final Map<String, Set<Long>> revoked = new ConcurrentHashMap<>();

    /** 이 회원의 지금 열린 모든 세션에서 roomId 실시간 메시지 차단 */
    public void revoke(String username, Long roomId) {
        SimpUser user = userRegistry.getObject().getUser(username);
        if (user == null) {
            return;
        }
        for (SimpSession session : user.getSessions()) {
            revoked.computeIfAbsent(session.getId(), k -> ConcurrentHashMap.newKeySet()).add(roomId);
        }
    }

    /** 다시 구독이 허용됨 (재참여 후 SUBSCRIBE) → 차단 해제 */
    public void restore(String sessionId, Long roomId) {
        Set<Long> rooms = sessionId == null ? null : revoked.get(sessionId);
        if (rooms != null) {
            rooms.remove(roomId);
        }
    }

    boolean isRevoked(String sessionId, Long roomId) {
        Set<Long> rooms = sessionId == null ? null : revoked.get(sessionId);
        return rooms != null && rooms.contains(roomId);
    }

    /**
     * 양방향에 등록:
     * - 클라이언트 → 서버(SUBSCRIBE): 권한 검사(StompAuthorizationInterceptor)를 통과한 구독이면 차단 해제
     * - 서버 → 클라이언트(MESSAGE): 차단된 세션·방이면 버림
     */
    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        if (revoked.isEmpty()) {
            return message;
        }
        // 브로커가 보내는 프레임은 STOMP 헤더가 아니라 Simp 헤더만 있으므로 공통 헤더로 읽음
        MessageHeaders headers = message.getHeaders();
        SimpMessageType type = SimpMessageHeaderAccessor.getMessageType(headers);
        String destination = SimpMessageHeaderAccessor.getDestination(headers);
        if (type == null || destination == null) {
            return message;
        }
        Matcher m = ROOM_TOPIC.matcher(destination);
        if (!m.matches()) {
            return message;
        }
        Long roomId = Long.valueOf(m.group(1));
        String sessionId = SimpMessageHeaderAccessor.getSessionId(headers);
        if (type == SimpMessageType.SUBSCRIBE) {
            restore(sessionId, roomId);
        } else if (type == SimpMessageType.MESSAGE && isRevoked(sessionId, roomId)) {
            return null; // 보내지 않음
        }
        return message;
    }

    @EventListener
    public void onDisconnect(SessionDisconnectEvent event) {
        revoked.remove(event.getSessionId());
    }
}
