package io.github.jihu1130.flowchat.domain.room.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** PATCH /api/rooms/{roomId} — 단체방 이름 바꾸기 (방장만) */
public record RoomRenameRequest(
        @NotBlank(message = "방 이름을 입력하세요")
        @Size(max = 30, message = "방 이름은 30자 이하여야 합니다")
        String name
) {
}
