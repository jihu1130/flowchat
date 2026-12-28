package io.github.jihu1130.flowchat.domain.member.controller;

import io.github.jihu1130.flowchat.domain.admin.SessionKicker;
import io.github.jihu1130.flowchat.domain.member.dto.MeResponse;
import io.github.jihu1130.flowchat.domain.member.dto.PasswordChangeRequest;
import io.github.jihu1130.flowchat.domain.member.dto.ProfileUpdateRequest;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import io.github.jihu1130.flowchat.domain.member.service.ProfileService;
import io.github.jihu1130.flowchat.global.security.PasswordAttemptLimiter;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/me")
@RequiredArgsConstructor
public class MemberApiController {

    private final MemberService memberService;
    private final ProfileService profileService;
    private final SessionKicker sessionKicker;
    private final PasswordAttemptLimiter attemptLimiter;

    /** 현재 로그인한 사용자 정보. 로그인 안 했으면(skip-login 모드 등) 204 No Content */
    @GetMapping
    public ResponseEntity<MeResponse> me(@AuthenticationPrincipal UserDetails user) {
        if (user == null) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok(memberService.getMe(user.getUsername()));
    }

    /** 닉네임 / 상태 메시지 변경 */
    @PatchMapping("/profile")
    public MeResponse updateProfile(@Valid @RequestBody ProfileUpdateRequest request,
                                    @AuthenticationPrincipal UserDetails user) {
        return profileService.updateProfile(requireLogin(user), request);
    }

    /** 비밀번호 변경 (현재 비밀번호 확인). 성공 시 204. 지금 로그인만 남기고 다른 기기·브라우저의 로그인은 모두 끊음 */
    @PutMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@Valid @RequestBody PasswordChangeRequest request,
                               @AuthenticationPrincipal UserDetails user, HttpSession session) {
        String username = requireLogin(user);
        String key = PasswordAttemptLimiter.confirmKey(username);
        attemptLimiter.requireAttempt(key);
        profileService.changePassword(username, request);
        attemptLimiter.succeeded(key);
        sessionKicker.kickExcept(username, session.getId(), "비밀번호가 변경되었습니다. 다시 로그인해 주세요");
    }

    /** 프로필 사진 올리기 (multipart, 필드명 file, 2MB 이하 PNG/JPG/GIF/WEBP) */
    @PostMapping(value = "/profile-image", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public MeResponse uploadImage(@RequestParam("file") MultipartFile file,
                                  @AuthenticationPrincipal UserDetails user) {
        return profileService.changeProfileImage(requireLogin(user), file);
    }

    /** 프로필 사진 삭제 → 기본 아바타 */
    @DeleteMapping("/profile-image")
    public MeResponse removeImage(@AuthenticationPrincipal UserDetails user) {
        return profileService.removeProfileImage(requireLogin(user));
    }

    private String requireLogin(UserDetails user) {
        if (user == null) {
            throw new AccessDeniedException("로그인이 필요합니다");
        }
        return user.getUsername();
    }
}
