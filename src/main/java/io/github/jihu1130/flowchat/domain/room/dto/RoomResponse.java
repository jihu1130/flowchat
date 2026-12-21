package io.github.jihu1130.flowchat.domain.room.dto;

import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;

import java.time.LocalDateTime;

/** ownerId: 방을 만든 회원 id → 프론트에서 내 방에만 삭제 버튼 표시 */
public record RoomResponse(Long id, String name, Long ownerId, LocalDateTime createdAt) {

    public static RoomResponse from(ChatRoom room) {
        return new RoomResponse(room.getId(), room.getName(), room.getOwner().getId(), room.getCreatedAt());
    }
}
