package io.github.jihu1130.flowchat.domain.room.dto;

import jakarta.validation.constraints.NotNull;

/** PUT /api/rooms/{roomId}/owner — 새 방장이 될 참여자 */
public record OwnerChangeRequest(@NotNull(message = "새 방장을 고르세요") Long memberId) {
}
