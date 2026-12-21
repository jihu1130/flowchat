package io.github.jihu1130.flowchat.domain.room.dto;

import io.github.jihu1130.flowchat.domain.member.dto.MemberSummary;
import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;

import java.time.LocalDateTime;

/**
 * type: GROUP(공개 방) / DIRECT(1:1 방)
 * ownerId: 방을 만든 회원 id → 공개 방에서 내 방에만 삭제 버튼 표시
 * partner: 1:1 방에서 "보는 사람 기준" 상대 회원 (공개 방은 null) → 프론트는 이 닉네임을 방 이름으로 표시
 * unreadCount: 요청한 회원 기준 안 읽은 메시지 수 (방 생성 알림 등 회원 기준이 없으면 0)
 */
public record RoomResponse(Long id, String name, String type, Long ownerId, MemberSummary partner,
                           LocalDateTime createdAt, long unreadCount) {

    /** 공개 방 (보는 사람 무관) */
    public static RoomResponse from(ChatRoom room) {
        return from(room, null, 0);
    }

    /** viewerId 기준 (1:1 방의 상대 계산) */
    public static RoomResponse from(ChatRoom room, Long viewerId, long unreadCount) {
        Member partner = viewerId == null ? null : room.partnerOf(viewerId);
        return new RoomResponse(room.getId(), room.getName(), room.getType().name(), room.getOwner().getId(),
                partner == null ? null : MemberSummary.from(partner), room.getCreatedAt(), unreadCount);
    }
}
