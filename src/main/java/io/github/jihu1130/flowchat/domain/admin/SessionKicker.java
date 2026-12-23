package io.github.jihu1130.flowchat.domain.admin;

import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 회원의 로그인 세션을 끊음 (정지되거나 권한이 바뀐 회원).
 * - HTTP 세션 만료 → 다음 요청부터 로그인 화면으로
 * - 열려 있는 채팅 화면에는 /user/queue/account 로 알림 → 화면이 스스로 로그인 화면으로 이동
 * (정지된 회원이 WebSocket으로 보내는 메시지는 StompAuthorizationInterceptor 에서도 차단)
 */
@Component
@RequiredArgsConstructor
public class SessionKicker {

    public static final String ACCOUNT_QUEUE = "/queue/account";

    private final SessionRegistry sessionRegistry;
    private final SimpMessagingTemplate messagingTemplate;

    public void kick(String username, String reason) {
        for (Object principal : sessionRegistry.getAllPrincipals()) {
            String name = principal instanceof UserDetails u ? u.getUsername() : String.valueOf(principal);
            if (name.equals(username)) {
                sessionRegistry.getAllSessions(principal, false).forEach(SessionInformation::expireNow);
            }
        }
        messagingTemplate.convertAndSendToUser(username, ACCOUNT_QUEUE, Map.of("type", "SIGNED_OUT", "reason", reason));
    }
}
