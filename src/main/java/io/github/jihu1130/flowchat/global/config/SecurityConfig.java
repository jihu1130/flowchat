package io.github.jihu1130.flowchat.global.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * 기본 보안 설정.
 *
 * - 정적 리소스(css, js)와 로그인/회원가입 관련 경로는 누구나 접근 가능
 * - 그 외 모든 요청(/, /api/**, /ws 등)은 로그인 필요
 * - 로그인은 Spring Security 기본 로그인 폼(/login) 사용
 *
 * 사용자 계정은 UserDetailsService 빈을 직접 구현하면 그걸 사용합니다.
 * 구현 전에는 Spring Boot가 만든 기본 계정(user / 실행 로그에 찍히는 비밀번호)으로 로그인할 수 있습니다.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(SecurityConfig.class);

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
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/css/**", "/js/**", "/images/**", "/favicon.ico").permitAll()
                .requestMatchers("/login", "/signup", "/error").permitAll()
                .anyRequest().authenticated()
            )
            .formLogin(form -> form
                .loginPage("/login")              // templates/login.html (직접 만든 로그인 화면)
                .defaultSuccessUrl("/", true)
                .permitAll()
            )
            .logout(logout -> logout
                .logoutSuccessUrl("/login?logout")
                .permitAll()
            )
            // 프론트의 fetch(JSON) 요청과 WebSocket 핸드셰이크는 CSRF 토큰을 보내지 않으므로 제외.
            // (같은 출처 세션 쿠키로 인증되며, 폼 요청은 계속 CSRF 보호를 받음)
            // /logout: 정적 채팅 화면(index.html)에서 토큰 없이 로그아웃 버튼을 쓰기 위해 제외
            .csrf(csrf -> csrf.ignoringRequestMatchers("/api/**", "/ws/**", "/logout"));

        return http.build();
    }

    /** 회원가입 시 비밀번호는 반드시 이 인코더로 암호화해서 저장하세요. (기본: bcrypt) */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
