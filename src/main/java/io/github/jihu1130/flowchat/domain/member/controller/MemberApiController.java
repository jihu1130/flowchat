package io.github.jihu1130.flowchat.domain.member.controller;

import io.github.jihu1130.flowchat.domain.member.dto.MeResponse;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class MemberApiController {

    private final MemberService memberService;

    /** 현재 로그인한 사용자 정보. 로그인 안 했으면(skip-login 모드 등) 204 No Content */
    @GetMapping("/me")
    public ResponseEntity<MeResponse> me(@AuthenticationPrincipal UserDetails user) {
        if (user == null) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok(memberService.getMe(user.getUsername()));
    }
}
