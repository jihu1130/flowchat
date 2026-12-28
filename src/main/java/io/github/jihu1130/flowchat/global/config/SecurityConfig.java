package io.github.jihu1130.flowchat.global.config;

import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.global.security.LoginAttemptFilter;
import io.github.jihu1130.flowchat.global.security.PasswordAttemptLimiter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.core.session.SessionRegistryImpl;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.ExceptionMappingAuthenticationFailureHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.session.HttpSessionEventPublisher;

import java.util.Map;

/**
 * 기본 보안 설정.
 *
 * - 정적 리소스(css, js)와 로그인/회원가입 관련 경로는 누구나 접근 가능
 * - 소개 페이지(/, /index.html)도 누구나. 소개 페이지가 로그인 여부를 묻는 GET /api/me 는 비로그인이면 204
 * - 그 외 모든 요청(채팅 화면 /chat.html, /api/**, /ws 등)은 로그인 필요. 로그인하면 /chat.html 로
 * - 관리자 페이지(/admin)와 /api/admin/** 는 관리자만 (세션이 아닌 DB의 현재 권한으로 판단: AdminAuthorizationManager)
 * - 로그인 세션을 SessionRegistry에 기록 → 관리자가 회원을 정지하면 그 회원의 세션을 바로 끊을 수 있음
 * - 로그인은 Spring Security 기본 로그인 폼(/login) 사용. 연속 5번 틀리면 5분 막힘 (LoginAttemptFilter)
 *
 * 사용자 계정은 UserDetailsService 빈을 직접 구현하면 그걸 사용합니다.
 * 구현 전에는 Spring Boot가 만든 기본 계정(user / 실행 로그에 찍히는 비밀번호)으로 로그인할 수 있습니다.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

    /** 채팅 화면 (static/chat.html). 로그인 성공 후 이동하는 곳 */
    public static final String CHAT_PAGE = "/chat.html";

    /**
     * 개발용: 로그인 없이 모든 요청 허용.
     * application-secret.yaml(로컬 전용, git 제외)에 app.security.skip-login: true 일 때만 켜짐.
     */
    @Bean
    @ConditionalOnBooleanProperty("app.security.skip-login")
    public SecurityFilterChain devSecurityFilterChain(HttpSecurity http) throws Exception {
        log.warn("⚠ app.security.skip-login=true : 로그인 없이 모든 요청을 허용합니다 (개발 전용)");
        http
            .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
            .csrf(csrf -> csrf.disable());
        return http.build();
    }

    @Bean
    @ConditionalOnBooleanProperty(name = "app.security.skip-login", havingValue = false, matchIfMissing = true)
    public SecurityFilterChain securityFilterChain(HttpSecurity http, AdminAuthorizationManager adminAuthorization,
                                                   PasswordAttemptLimiter attemptLimiter, MemberRepository memberRepository) throws Exception {
        http
            .addFilterBefore(new LoginAttemptFilter(attemptLimiter, memberRepository), UsernamePasswordAuthenticationFilter.class)
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/css/**", "/js/**", "/images/**", "/favicon.ico").permitAll()
                .requestMatchers("/login", "/signup", "/error").permitAll()
                .requestMatchers("/", "/index.html").permitAll()               // 소개 페이지
                .requestMatchers(HttpMethod.GET, "/api/me").permitAll()        // 비로그인이면 204 (컨트롤러)
                .requestMatchers("/admin", "/admin.html", "/api/admin/**").access(adminAuthorization) // DB의 현재 권한으로 판단
                .anyRequest().authenticated()
            )
            .formLogin(form -> form
                .loginPage("/login")              // templates/login.html (직접 만든 로그인 화면)
                .defaultSuccessUrl(CHAT_PAGE, true)   // 로그인하면 바로 채팅 화면 (소개 페이지가 아니라)
                .failureHandler(loginFailureHandler())
                .permitAll()
            )
            .logout(logout -> logout
                .logoutSuccessUrl("/login?logout")
                .permitAll()
            )
            // 동시 로그인 수는 제한하지 않고(-1) 세션 목록만 기록. 끊긴 세션으로 요청하면 로그인 화면으로
            .sessionManagement(session -> session
                .maximumSessions(-1)
                .sessionRegistry(sessionRegistry())
                .expiredUrl("/login?expired")
            )
            // 프론트의 fetch(JSON) 요청과 WebSocket 핸드셰이크는 CSRF 토큰을 보내지 않으므로 제외.
            // (같은 출처 세션 쿠키로 인증되며, 폼 요청은 계속 CSRF 보호를 받음)
            // /logout: 정적 채팅 화면(index.html)에서 토큰 없이 로그아웃 버튼을 쓰기 위해 제외
            .csrf(csrf -> csrf.ignoringRequestMatchers("/api/**", "/ws/**", "/logout"));

        return http.build();
    }

    /** 정지된 계정이면 /login?suspended, 그 외 실패는 /login?error */
    private ExceptionMappingAuthenticationFailureHandler loginFailureHandler() {
        var handler = new ExceptionMappingAuthenticationFailureHandler();
        handler.setExceptionMappings(Map.of(DisabledException.class.getName(), "/login?suspended"));
        handler.setDefaultFailureUrl("/login?error");
        return handler;
    }

    /** 로그인 중인 세션 목록 (SessionKicker가 사용) */
    @Bean
    public SessionRegistry sessionRegistry() {
        return new SessionRegistryImpl();
    }

    /** 세션이 끝나면(로그아웃/만료) SessionRegistry에서도 지워지도록 이벤트 발행 */
    @Bean
    public HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }

    /** 회원가입 시 비밀번호는 반드시 이 인코더로 암호화해서 저장하세요. (기본: bcrypt) */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
