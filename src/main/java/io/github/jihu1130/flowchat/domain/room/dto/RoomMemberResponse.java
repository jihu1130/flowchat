package io.github.jihu1130.flowchat.domain.room.dto;

import io.github.jihu1130.flowchat.domain.member.entity.Member;

import java.time.LocalDateTime;

/** 단체방 참여자 한 명. owner = 방장 */
public record RoomMemberResponse(Long id, String username, String nickname, String profileImageUrl,
                                 boolean owner, LocalDateTime joinedAt) {

    public static RoomMemberResponse of(Member m, boolean owner, LocalDateTime joinedAt) {
        return new RoomMemberResponse(m.getId(), m.getUsername(), m.getNickname(), m.getProfileImageUrl(), owner, joinedAt);
    }
}
