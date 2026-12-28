package io.github.jihu1130.flowchat.global.security;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * POST /login 앞에서 시도 횟수 확인. 막혔으면 비밀번호를 확인하지 않고 로그인 화면으로.
 * 없는 아이디도 똑같이 세고 막음 → 막히는지로 아이디가 있는지 알 수 없게.
 * (빈으로 등록하면 모든 요청의 서블릿 필터로도 걸리므로 SecurityConfig에서 직접 만듦)
 */
@RequiredArgsConstructor
public class LoginAttemptFilter extends OncePerRequestFilter {

    /** Spring Security의 로그인 처리와 같은 방식으로 주소를 비교 → 주소를 다르게 써서 건너뛸 수 없게 */
    private static final RequestMatcher LOGIN = PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, "/login");

    private final PasswordAttemptLimiter limiter;
    private final MemberRepository memberRepository;

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !LOGIN.matches(request);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String typed = request.getParameter("username");
        String username = typed == null ? "" : typed.trim();
        // MySQL은 대소문자·악센트가 달라도 같은 아이디로 찾음(alice = ALICE = álice)
        // → 글자를 바꿔 가며 횟수를 새로 얻지 못하게, 실제로 찾아지는 회원의 아이디로 셈
        String account = memberRepository.findByUsername(username).map(Member::getUsername).orElse(username);
        if (!limiter.tryAttempt(PasswordAttemptLimiter.loginKey(account, request.getRemoteAddr()))) {
            response.sendRedirect(request.getContextPath() + "/login?error&locked");
            return;
        }
        chain.doFilter(request, response);
    }
}
