package io.github.jihu1130.flowchat.global.config;

import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;
import org.springframework.web.socket.handler.WebSocketHandlerDecoratorFactory;
import org.springframework.web.socket.server.support.HttpSessionHandshakeInterceptor;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 지금 열려 있는 WebSocket 연결 목록.
 * HTTP 세션이 만료돼도 이미 열린 WebSocket은 저절로 닫히지 않으므로,
 * 로그인을 끊을 때(SessionKicker) 서버가 직접 닫을 수 있게 기억해 둠.
 */
@Component
public class WebSocketSessionTracker implements WebSocketHandlerDecoratorFactory {

    private final Map<String, WebSocketSession> sessions = new ConcurrentHashMap<>();

    @Override
    public WebSocketHandler decorate(WebSocketHandler handler) {
        return new WebSocketHandlerDecorator(handler) {
            @Override
            public void afterConnectionEstablished(WebSocketSession session) throws Exception {
                sessions.put(session.getId(), session);
                super.afterConnectionEstablished(session);
            }

            @Override
            public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
                sessions.remove(session.getId());
                super.afterConnectionClosed(session, status);
            }
        };
    }

    /** 이 회원의 열린 연결 id들. keepHttpSessionId로 로그인한 화면(탭)의 연결은 뺌 (null이면 전부) */
    public List<String> findIds(String username, String keepHttpSessionId) {
        return sessions.values().stream()
                .filter(s -> s.getPrincipal() != null && username.equals(s.getPrincipal().getName()))
                .filter(s -> keepHttpSessionId == null || !keepHttpSessionId.equals(
                        s.getAttributes().get(HttpSessionHandshakeInterceptor.HTTP_SESSION_ID_ATTR_NAME)))
                .map(WebSocketSession::getId)
                .toList();
    }

    public void close(String sessionId) {
        WebSocketSession session = sessions.get(sessionId);
        if (session == null) {
            return; // 화면이 먼저 스스로 끊음
        }
        try {
            session.close(CloseStatus.POLICY_VIOLATION);
        } catch (IOException e) {
            // 이미 끊어진 연결
        }
    }
}
