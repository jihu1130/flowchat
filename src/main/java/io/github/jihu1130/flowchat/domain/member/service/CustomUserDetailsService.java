package io.github.jihu1130.flowchat.domain.member.service;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 로그인할 때 Spring Security가 호출: 아이디로 DB에서 회원을 찾아 넘겨줌.
 * 비밀번호 비교는 Security가 PasswordEncoder로 알아서 함.
 * (이 빈이 있으면 Spring의 임시 계정 'user'는 더 이상 만들어지지 않음)
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CustomUserDetailsService implements UserDetailsService {

    private final MemberRepository memberRepository;

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        Member member = memberRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("회원을 찾을 수 없습니다: " + username));

        return User.withUsername(member.getUsername())
                .password(member.getPassword())
                .roles(member.getRole().name())
                .disabled(member.isSuspended() || member.isWithdrawn()) // 정지·탈퇴한 계정은 로그인 불가
                .build();
    }
}
