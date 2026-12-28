package io.github.jihu1130.flowchat.domain.block.dto;

import jakarta.validation.constraints.NotNull;

/** POST /api/blocks */
public record BlockRequest(@NotNull(message = "차단할 회원을 고르세요") Long memberId) {
}
