package io.github.jihu1130.flowchat.domain.member;

import io.github.jihu1130.flowchat.domain.member.dto.MeResponse;
import io.github.jihu1130.flowchat.domain.member.dto.PasswordChangeRequest;
import io.github.jihu1130.flowchat.domain.member.dto.ProfileUpdateRequest;
import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import io.github.jihu1130.flowchat.domain.member.service.ProfileImageStorage;
import io.github.jihu1130.flowchat.domain.member.service.ProfileService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 프로필 사진은 트랜잭션 커밋 후 이전 파일을 지우므로, 이 테스트는 @Transactional 없이
 * 실제로 커밋되게 실행하고 회원 아이디를 테스트마다 다르게 사용
 */
@SpringBootTest
class ProfileServiceTest {

    /** PNG 파일의 앞부분(시그니처) + 아무 데이터 */
    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D, 1, 2, 3};

    @Autowired ProfileService profileService;
    @Autowired MemberService memberService;
    @Autowired MemberRepository memberRepository;
    @Autowired PasswordEncoder passwordEncoder;
    @Autowired ProfileImageStorage storage;

    String username;

    @BeforeEach
    void setUp() {
        username = "p" + System.nanoTime() % 1_000_000_000L;
        memberService.signup(new SignupRequest(username, "프로필", "password123"));
    }

    @Test
    @DisplayName("닉네임/상태 메시지 변경: 앞뒤 공백 제거, 빈 상태 메시지는 지움")
    void updateProfile() {
        MeResponse me = profileService.updateProfile(username, new ProfileUpdateRequest("  새이름  ", "  공부 중  "));
        assertThat(me.nickname()).isEqualTo("새이름");
        assertThat(me.statusMessage()).isEqualTo("공부 중");

        me = profileService.updateProfile(username, new ProfileUpdateRequest("새이름", "   "));
        assertThat(me.statusMessage()).isNull();
    }

    @Test
    @DisplayName("비밀번호 변경: 현재 비밀번호가 맞아야 하고, 바꾼 뒤엔 새 비밀번호만 맞는다")
    void changePassword() {
        assertThatThrownBy(() -> profileService.changePassword(username, new PasswordChangeRequest("wrong-pw", "newpassword1")))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("현재 비밀번호가 일치하지 않습니다");
        assertThatThrownBy(() -> profileService.changePassword(username, new PasswordChangeRequest("password123", "password123")))
                .isInstanceOf(IllegalArgumentException.class);

        profileService.changePassword(username, new PasswordChangeRequest("password123", "newpassword1"));

        String encoded = memberRepository.findByUsername(username).orElseThrow().getPassword();
        assertThat(passwordEncoder.matches("newpassword1", encoded)).isTrue();
        assertThat(passwordEncoder.matches("password123", encoded)).isFalse();
    }

    @Test
    @DisplayName("프로필 사진: PNG는 저장되고, 교체하면 이전 파일은 지워진다")
    void profileImage_uploadAndReplace() {
        MeResponse first = profileService.changeProfileImage(username, new MockMultipartFile("file", "a.png", "image/png", PNG));
        Path firstFile = storage.getProfileDir().resolve(first.profileImageUrl().substring("/uploads/profile/".length()));
        assertThat(first.profileImageUrl()).startsWith("/uploads/profile/").endsWith(".png");
        assertThat(Files.exists(firstFile)).isTrue();

        MeResponse second = profileService.changeProfileImage(username, new MockMultipartFile("file", "b.png", "image/png", PNG));
        assertThat(second.profileImageUrl()).isNotEqualTo(first.profileImageUrl());
        assertThat(Files.exists(firstFile)).isFalse();

        MeResponse removed = profileService.removeProfileImage(username);
        assertThat(removed.profileImageUrl()).isNull();
    }

    @Test
    @DisplayName("프로필 사진: 이름/타입을 이미지로 속여도 실제 내용이 이미지가 아니면 거부 (SVG/HTML 차단)")
    void profileImage_rejectsNonImage() {
        var svg = new MockMultipartFile("file", "evil.png", "image/png", "<svg onload=alert(1)>".getBytes());
        assertThatThrownBy(() -> profileService.changeProfileImage(username, svg))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("PNG, JPG, GIF, WEBP");

        var empty = new MockMultipartFile("file", "x.png", "image/png", new byte[0]);
        assertThatThrownBy(() -> profileService.changeProfileImage(username, empty)).isInstanceOf(IllegalArgumentException.class);

        byte[] big = new byte[(int) ProfileImageStorage.MAX_SIZE + 1];
        System.arraycopy(PNG, 0, big, 0, PNG.length);
        var tooBig = new MockMultipartFile("file", "big.png", "image/png", big);
        assertThatThrownBy(() -> profileService.changeProfileImage(username, tooBig))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("이미지는 2MB 이하여야 합니다");
    }
}
