package io.github.jihu1130.flowchat.domain.admin.controller;

import io.github.jihu1130.flowchat.domain.admin.service.AdminService;
import io.github.jihu1130.flowchat.domain.admin.SessionKicker;
import io.github.jihu1130.flowchat.domain.admin.dto.AdminMemberPage;
import io.github.jihu1130.flowchat.domain.admin.dto.AdminMemberResponse;
import io.github.jihu1130.flowchat.domain.admin.dto.AdminStatsResponse;
import io.github.jihu1130.flowchat.domain.admin.dto.RoleChangeRequest;
import io.github.jihu1130.flowchat.domain.admin.dto.SuspendRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

/** 관리자 전용 API (/api/admin/** 는 SecurityConfig에서 ROLE_ADMIN만 허용) */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminApiController {

    private final AdminService adminService;
    private final SessionKicker sessionKicker;

    @GetMapping("/stats")
    public AdminStatsResponse stats(@AuthenticationPrincipal UserDetails user) {
        return adminService.stats(name(user));
    }

    /** 회원 목록 10명씩. page는 0부터, query가 있으면 비슷한 순 */
    @GetMapping("/members")
    public AdminMemberPage members(@RequestParam(name = "query", required = false) String query,
                                   @RequestParam(name = "page", defaultValue = "0") int page,
                                   @AuthenticationPrincipal UserDetails user) {
        return adminService.members(name(user), query, page);
    }

    /** 권한 변경 → 대상은 다시 로그인해야 새 권한이 적용되므로 세션을 끊음 */
    @PatchMapping("/members/{memberId}/role")
    public AdminMemberResponse changeRole(@PathVariable("memberId") Long memberId,
                                          @Valid @RequestBody RoleChangeRequest request,
                                          @AuthenticationPrincipal UserDetails user) {
        AdminMemberResponse changed = adminService.changeRole(name(user), memberId, request.role());
        sessionKicker.kick(changed.username(), "권한이 변경되었습니다. 다시 로그인해 주세요");
        return changed;
    }

    /** 정지 / 해제. 정지하면 바로 로그아웃시킴 */
    @PatchMapping("/members/{memberId}/suspended")
    public AdminMemberResponse changeSuspended(@PathVariable("memberId") Long memberId,
                                               @RequestBody SuspendRequest request,
                                               @AuthenticationPrincipal UserDetails user) {
        AdminMemberResponse changed = adminService.changeSuspended(name(user), memberId, request.suspended());
        if (changed.suspended()) {
            sessionKicker.kick(changed.username(), "관리자에 의해 계정이 정지되었습니다");
        }
        return changed;
    }

    private static String name(UserDetails user) {
        return user == null ? null : user.getUsername();
    }
}
