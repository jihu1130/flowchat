package io.github.jihu1130.flowchat.domain.member.dto;

import io.github.jihu1130.flowchat.domain.member.entity.Member;

/** 다른 회원을 보여줄 때 쓰는 공개 정보 (친구 목록, 검색 결과, 1:1 상대 등) */
public record MemberSummary(Long id, String username, String nickname, String statusMessage, String profileImageUrl) {

    public static MemberSummary from(Member m) {
        return new MemberSummary(m.getId(), m.getUsername(), m.getNickname(), m.getStatusMessage(), m.getProfileImageUrl());
    }
}
