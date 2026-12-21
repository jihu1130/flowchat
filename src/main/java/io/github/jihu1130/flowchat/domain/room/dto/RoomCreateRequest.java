package io.github.jihu1130.flowchat.domain.room.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RoomCreateRequest(
        @NotBlank(message = "방 이름을 입력하세요")
        @Size(max = 30, message = "방 이름은 30자 이하여야 합니다")
        String name
) {
}
