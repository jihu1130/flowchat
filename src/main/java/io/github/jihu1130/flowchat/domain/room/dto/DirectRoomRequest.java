package io.github.jihu1130.flowchat.domain.room.dto;

import jakarta.validation.constraints.NotNull;

/** POST /api/rooms/direct : 이 친구와 1:1 방 열기 */
public record DirectRoomRequest(@NotNull(message = "friendId를 입력하세요") Long friendId) {
}
