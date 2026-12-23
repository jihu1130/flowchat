package io.github.jihu1130.flowchat.domain.admin.dto;

import io.github.jihu1130.flowchat.domain.member.entity.Member;

import java.time.LocalDateTime;

/** 관리 화면 회원 한 줄 */
public record AdminMemberResponse(Long id, String username, String nickname, String profileImageUrl,
                                  String role, boolean suspended, LocalDateTime createdAt) {

    public static AdminMemberResponse from(Member m) {
        return new AdminMemberResponse(m.getId(), m.getUsername(), m.getNickname(), m.getProfileImageUrl(),
                m.getRole().name(), m.isSuspended(), m.getCreatedAt());
    }
}
