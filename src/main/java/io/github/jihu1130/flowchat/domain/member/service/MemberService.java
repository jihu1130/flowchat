package io.github.jihu1130.flowchat.domain.member.service;

import io.github.jihu1130.flowchat.domain.member.dto.MeResponse;
import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MemberService {

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;

    /**
     * 회원가입.
     * @throws IllegalArgumentException 아이디가 이미 있을 때 (메시지를 화면에 그대로 보여줌)
     */
    @Transactional
    public void signup(SignupRequest request) {
        String username = request.username().trim();
        if (memberRepository.existsByUsername(username)) {
            throw new IllegalArgumentException("이미 사용 중인 아이디입니다");
        }

        Member member = Member.create(
                username,
                passwordEncoder.encode(request.password()),
                request.nickname().trim()
        );

        try {
            memberRepository.saveAndFlush(member);
        } catch (DataIntegrityViolationException e) {
            // 동시에 같은 아이디로 가입한 경우 (DB unique 제약에 걸림)
            throw new IllegalArgumentException("이미 사용 중인 아이디입니다");
        }
    }

    public MeResponse getMe(String username) {
        Member member = memberRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalStateException("회원을 찾을 수 없습니다: " + username));
        return MeResponse.from(member);
    }
}
