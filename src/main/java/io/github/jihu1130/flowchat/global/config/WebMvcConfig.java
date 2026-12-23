package io.github.jihu1130.flowchat.global.config;

import io.github.jihu1130.flowchat.domain.member.service.ProfileImageStorage;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 화면만 보여주는 단순 페이지 연결 (컨트롤러 없이 GET → 템플릿) + 업로드 파일 제공.
 * 주의: 같은 주소를 @Controller에서도 매핑하면(예: /signup) 컨트롤러가 우선이라
 *       여기 등록한 GET이 무시되고 405가 남 → 그런 주소는 컨트롤러에서 GET도 처리할 것.
 */
@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final ProfileImageStorage profileImageStorage;

    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addViewController("/login").setViewName("login"); // templates/login.html
        registry.addViewController("/admin").setViewName("forward:/admin.html"); // static/admin.html (관리자만)
        registry.addViewController("/chat").setViewName("forward:/chat.html");   // static/chat.html (로그인 필요, 짧은 주소)
    }

    /** /uploads/profile/{파일명} → 업로드 폴더의 프로필 사진 (로그인한 사용자만, SecurityConfig) */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/uploads/profile/**")
                .addResourceLocations(profileImageStorage.getProfileDir().toUri().toString());
    }
}
