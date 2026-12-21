package io.github.jihu1130.flowchat.domain.read.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** PUT /api/rooms/{roomId}/read 요청: 이 메시지까지 읽었음 */
public record MarkReadRequest(
        @NotNull(message = "messageId를 입력하세요")
        @PositiveOrZero(message = "messageId가 올바르지 않습니다")
        Long messageId
) {
}
