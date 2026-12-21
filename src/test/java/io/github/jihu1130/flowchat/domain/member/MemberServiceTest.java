package io.github.jihu1130.flowchat.domain.member;

import io.github.jihu1130.flowchat.domain.member.dto.MeResponse;
import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@Transactional // 각 테스트 후 롤백 → 테스트끼리 데이터가 섞이지 않음
class MemberServiceTest {

    @Autowired MemberService memberService;
    @Autowired MemberRepository memberRepository;
    @Autowired PasswordEncoder passwordEncoder;

    @Test
    @DisplayName("회원가입하면 비밀번호는 암호화되어 저장된다")
    void signup_encodesPassword() {
        memberService.signup(new SignupRequest("alice", "앨리스", "password123"));

        Member saved = memberRepository.findByUsername("alice").orElseThrow();
        assertThat(saved.getNickname()).isEqualTo("앨리스");
        assertThat(saved.getPassword()).isNotEqualTo("password123");
        assertThat(passwordEncoder.matches("password123", saved.getPassword())).isTrue();
    }

    @Test
    @DisplayName("아이디와 닉네임 앞뒤 공백은 제거된다")
    void signup_trimsInput() {
        memberService.signup(new SignupRequest("  bob  ", "  밥  ", "password123"));

        Member saved = memberRepository.findByUsername("bob").orElseThrow();
        assertThat(saved.getNickname()).isEqualTo("밥");
    }

    @Test
    @DisplayName("이미 있는 아이디로 가입하면 예외가 발생한다")
    void signup_duplicateUsername() {
        memberService.signup(new SignupRequest("alice", "앨리스", "password123"));

        assertThatThrownBy(() -> memberService.signup(new SignupRequest("alice", "다른사람", "password456")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("이미 사용 중인 아이디입니다");
    }

    @Test
    @DisplayName("getMe는 아이디로 회원 정보를 돌려준다")
    void getMe() {
        memberService.signup(new SignupRequest("alice", "앨리스", "password123"));

        MeResponse me = memberService.getMe("alice");

        assertThat(me.username()).isEqualTo("alice");
        assertThat(me.nickname()).isEqualTo("앨리스");
        assertThat(me.id()).isNotNull();
    }
}
