package io.github.jihu1130.flowchat.domain.room.dto;

import io.github.jihu1130.flowchat.domain.member.dto.MemberSummary;
import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;

import java.time.LocalDateTime;

/**
 * type: GROUP(단체방) / DIRECT(1:1 방)
 * visibility: 단체방의 PUBLIC(공개, 둘러보기에서 참여 가능) / PRIVATE(비공개, 초대받은 사람만). 1:1 방은 PRIVATE
 * ownerId: 방장 회원 id → 방장에게만 삭제·내보내기 버튼 표시
 * partner: 1:1 방에서 "보는 사람 기준" 상대 회원 (단체방은 null) → 프론트는 이 닉네임을 방 이름으로 표시
 * memberCount: 단체방 참여 인원 (1:1 방은 2)
 * unreadCount: 요청한 회원 기준 안 읽은 메시지 수 (방 생성 알림 등 회원 기준이 없으면 0)
 * mentionCount: 그중 나를 멘션(@아이디)한 메시지 수 → 목록에 "@" 표시
 */
public record RoomResponse(Long id, String name, String type, String visibility, Long ownerId, MemberSummary partner,
                           long memberCount, LocalDateTime createdAt, long unreadCount, long mentionCount) {

    /** 보는 사람과 무관한 정보만 (skip-login 목록) */
    public static RoomResponse from(ChatRoom room, long memberCount) {
        return from(room, null, memberCount, 0);
    }

    /** viewerId 기준 (1:1 방의 상대 계산) */
    public static RoomResponse from(ChatRoom room, Long viewerId, long memberCount, long unreadCount) {
        return from(room, viewerId, memberCount, unreadCount, 0);
    }

    public static RoomResponse from(ChatRoom room, Long viewerId, long memberCount, long unreadCount, long mentionCount) {
        Member partner = viewerId == null ? null : room.partnerOf(viewerId);
        return new RoomResponse(room.getId(), room.getName(), room.getType().name(), room.getVisibility().name(),
                room.getOwner().getId(), partner == null ? null : MemberSummary.from(partner),
                room.isDirect() ? 2 : memberCount, room.getCreatedAt(), unreadCount, mentionCount);
    }
}
