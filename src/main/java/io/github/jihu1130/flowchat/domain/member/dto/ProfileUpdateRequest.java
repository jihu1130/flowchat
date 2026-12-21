package io.github.jihu1130.flowchat.domain.member.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** PATCH /api/me/profile */
public record ProfileUpdateRequest(
        @NotBlank(message = "닉네임을 입력하세요")
        @Size(max = 20, message = "닉네임은 20자 이하여야 합니다")
        String nickname,

        @Size(max = 60, message = "상태 메시지는 60자 이하여야 합니다")
        String statusMessage
) {
}
