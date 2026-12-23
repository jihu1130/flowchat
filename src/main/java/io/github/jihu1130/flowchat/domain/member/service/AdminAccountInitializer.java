package io.github.jihu1130.flowchat.domain.member.service;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.entity.Role;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 앱 시작 시 관리자 계정 준비.
 * - 계정이 없으면 app.admin.username / app.admin.password 로 생성 (권한 ADMIN)
 *   (비밀번호는 git에 올라가지 않는 application-secret.yaml 에 설정. 없으면 생성하지 않음)
 * - 이미 있으면 권한만 ADMIN으로 맞춤 (비밀번호는 건드리지 않음 → 바꾼 비밀번호가 재시작 때 되돌아가지 않음)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdminAccountInitializer implements ApplicationRunner {

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${app.admin.username:admin}")
    private String username;

    @Value("${app.admin.password:}")
    private String password;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        memberRepository.findByUsername(username).ifPresentOrElse(member -> {
            if (member.getRole() != Role.ADMIN) {
                member.changeRole(Role.ADMIN);
                log.info("관리자 권한 부여: {}", username);
            }
        }, () -> {
            if (password == null || password.isBlank()) {
                log.warn("app.admin.password 가 없어 관리자 계정({})을 만들지 않았습니다. application-secret.yaml 에 설정하세요", username);
                return;
            }
            Member admin = Member.create(username, passwordEncoder.encode(password), "관리자");
            admin.changeRole(Role.ADMIN);
            memberRepository.save(admin);
            log.info("관리자 계정 생성: {}", username);
        });
    }
}
