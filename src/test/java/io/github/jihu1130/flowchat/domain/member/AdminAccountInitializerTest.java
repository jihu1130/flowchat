package io.github.jihu1130.flowchat.domain.member;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.entity.Role;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.member.service.AdminAccountInitializer;
import io.github.jihu1130.flowchat.domain.member.service.CustomUserDetailsService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@Transactional
class AdminAccountInitializerTest {

    @Autowired AdminAccountInitializer initializer;
    @Autowired MemberRepository memberRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired CustomUserDetailsService userDetailsService;

    @Test
    @DisplayName("앱 시작 시 설정한 비밀번호로 admin 관리자 계정이 만들어진다")
    void createsAdminOnStartup() {
        Member admin = memberRepository.findByUsername("admin").orElseThrow();
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(passwordEncoder.matches("test-admin-pw", admin.getPassword())).isTrue();
        assertThat(userDetailsService.loadUserByUsername("admin").getAuthorities())
                .extracting(GrantedAuthority::getAuthority).containsExactly("ROLE_ADMIN");
    }

    @Test
    @DisplayName("이미 있는 계정이면 권한만 ADMIN으로 바꾸고 비밀번호는 그대로 둔다")
    void promotesExistingWithoutResettingPassword() {
        Member admin = memberRepository.findByUsername("admin").orElseThrow();
        admin.changeRole(Role.USER);
        admin.changePassword(passwordEncoder.encode("changed123"));

        initializer.run(null);

        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(passwordEncoder.matches("changed123", admin.getPassword())).isTrue();
        assertThat(memberRepository.findAll()).filteredOn(m -> m.getUsername().equals("admin")).hasSize(1);
    }

    @Test
    @DisplayName("새로 가입한 회원은 USER 권한")
    void newMemberIsUser() {
        Member m = memberRepository.save(Member.create("dave", passwordEncoder.encode("password123"), "데이브"));
        assertThat(m.getRole()).isEqualTo(Role.USER);
        assertThat(userDetailsService.loadUserByUsername("dave").getAuthorities())
                .extracting(GrantedAuthority::getAuthority).containsExactly("ROLE_USER");
    }
}
