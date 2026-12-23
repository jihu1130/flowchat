package io.github.jihu1130.flowchat.global.config;

import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.member.entity.Member;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.stereotype.Component;

import java.util.function.Supplier;

/**
 * 관리자 경로(/admin, /api/admin/**) 허용 여부를 "지금 DB의 권한"으로 판단.
 *
 * 세션에 저장된 권한(로그인할 때의 ROLE_*)만 보면, 로그인한 뒤에 권한이 바뀌었거나
 * 개발 중 재시작해도 세션이 유지될 때(devtools) 옛 권한이 남아 403이 나거나 반대로 계속 허용될 수 있음.
 * → 관리자 요청마다 회원을 다시 조회 (관리 화면은 요청이 적어서 부담 없음).
 */
@Component
@RequiredArgsConstructor
public class AdminAuthorizationManager implements AuthorizationManager<RequestAuthorizationContext> {

    private final MemberRepository memberRepository;

    @Override
    public AuthorizationResult authorize(Supplier<? extends Authentication> authentication, RequestAuthorizationContext context) {
        Authentication auth = authentication.get();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return new AuthorizationDecision(false);
        }
        boolean admin = memberRepository.findByUsername(auth.getName())
                .filter(m -> !m.isSuspended())
                .map(Member::isAdmin)
                .orElse(false);
        return new AuthorizationDecision(admin);
    }
}
