package io.github.jihu1130.flowchat.global.security;

import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.security.web.authentication.WebAuthenticationDetails;
import org.springframework.stereotype.Component;

/** 로그인에 성공하면 그 아이디·주소의 실패 횟수를 0으로 */
@Component
@RequiredArgsConstructor
public class LoginSuccessListener {

    private final PasswordAttemptLimiter limiter;

    @EventListener
    public void onSuccess(AuthenticationSuccessEvent event) {
        var authentication = event.getAuthentication();
        if (authentication.getDetails() instanceof WebAuthenticationDetails details) {
            limiter.succeeded(PasswordAttemptLimiter.loginKey(authentication.getName(), details.getRemoteAddress()));
        }
    }
}
