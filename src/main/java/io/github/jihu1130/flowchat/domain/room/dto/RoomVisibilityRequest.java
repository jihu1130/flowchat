package io.github.jihu1130.flowchat.domain.room.dto;

import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import jakarta.validation.constraints.NotNull;

/** PUT /api/rooms/{roomId}/visibility — PUBLIC(공개) / PRIVATE(비공개) */
public record RoomVisibilityRequest(@NotNull(message = "공개 여부를 고르세요") ChatRoom.Visibility visibility) {
}
