package io.github.jihu1130.flowchat.domain.member.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** PUT /api/me/password */
public record PasswordChangeRequest(
        @NotBlank(message = "현재 비밀번호를 입력하세요")
        String currentPassword,

        @NotBlank(message = "새 비밀번호를 입력하세요")
        @Size(min = 8, max = 64, message = "새 비밀번호는 8자 이상이어야 합니다")
        String newPassword
) {
}
