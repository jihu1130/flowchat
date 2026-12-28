package io.github.jihu1130.flowchat.domain.admin;

import io.github.jihu1130.flowchat.global.config.WebSocketSessionTracker;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

/**
 * 회원의 로그인 세션을 끊음 (정지되거나 권한이 바뀐 회원, 비밀번호를 바꾼 회원의 다른 로그인).
 * - HTTP 세션 만료 → 다음 요청부터 로그인 화면으로 (WebSocket 재연결도 안 됨)
 * - 열려 있는 채팅 화면에는 /user/queue/account 로 알림 → 화면이 스스로 로그인 화면으로 이동
 * - 알림을 무시하는 화면도 대화를 계속 받지 못하게 잠시 뒤 서버가 WebSocket을 닫음
 */
@Component
@RequiredArgsConstructor
public class SessionKicker {

    public static final String ACCOUNT_QUEUE = "/queue/account";

    /** 알림이 먼저 도착하도록 연결은 조금 뒤에 닫음 */
    private static final Executor AFTER_NOTICE = CompletableFuture.delayedExecutor(1, TimeUnit.SECONDS);

    private final SessionRegistry sessionRegistry;
    private final SimpMessagingTemplate messagingTemplate;
    private final WebSocketSessionTracker webSocketSessions;

    /** 이 회원의 모든 로그인을 끊음 */
    public void kick(String username, String reason) {
        kickExcept(username, null, reason);
    }

    /** keepHttpSessionId로 로그인한 곳만 남기고 끊음 (같은 브라우저의 다른 탭도 남음). null이면 전부 */
    public void kickExcept(String username, String keepHttpSessionId, String reason) {
        for (Object principal : sessionRegistry.getAllPrincipals()) {
            String name = principal instanceof UserDetails u ? u.getUsername() : String.valueOf(principal);
            if (name.equals(username)) {
                sessionRegistry.getAllSessions(principal, false).stream()
                        .filter(s -> !s.getSessionId().equals(keepHttpSessionId))
                        .forEach(SessionInformation::expireNow);
            }
        }
        List<String> targets = webSocketSessions.findIds(username, keepHttpSessionId);
        for (String sessionId : targets) {
            messagingTemplate.convertAndSendToUser(username, ACCOUNT_QUEUE,
                    Map.of("type", "SIGNED_OUT", "reason", reason), onlyTo(sessionId));
        }
        if (!targets.isEmpty()) {
            AFTER_NOTICE.execute(() -> targets.forEach(webSocketSessions::close));
        }
    }

    /** 회원의 여러 연결 중 이 연결에만 보내는 헤더 */
    private static Map<String, Object> onlyTo(String sessionId) {
        SimpMessageHeaderAccessor headers = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
        headers.setSessionId(sessionId);
        headers.setLeaveMutable(true);
        return headers.getMessageHeaders();
    }
}
