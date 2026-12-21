package io.github.jihu1130.flowchat.domain.room.dto;

import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;

import java.time.LocalDateTime;

/**
 * ownerId: 방을 만든 회원 id → 프론트에서 내 방에만 삭제 버튼 표시
 * unreadCount: 요청한 회원 기준 안 읽은 메시지 수 (방 생성 알림 등 회원 기준이 없으면 0)
 */
public record RoomResponse(Long id, String name, Long ownerId, LocalDateTime createdAt, long unreadCount) {

    public static RoomResponse from(ChatRoom room) {
        return from(room, 0);
    }

    public static RoomResponse from(ChatRoom room, long unreadCount) {
        return new RoomResponse(room.getId(), room.getName(), room.getOwner().getId(), room.getCreatedAt(), unreadCount);
    }
}
