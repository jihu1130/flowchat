package io.github.jihu1130.flowchat.domain.member.dto;

import io.github.jihu1130.flowchat.domain.member.entity.Member;

/** GET /api/me 응답: 현재 로그인한 사용자 (프로필 포함). role: USER / ADMIN (ADMIN이면 관리 탭 표시) */
public record MeResponse(Long id, String username, String nickname, String statusMessage, String profileImageUrl,
                         String role) {

    public static MeResponse from(Member member) {
        return new MeResponse(member.getId(), member.getUsername(), member.getNickname(),
                member.getStatusMessage(), member.getProfileImageUrl(), member.getRole().name());
    }
}
