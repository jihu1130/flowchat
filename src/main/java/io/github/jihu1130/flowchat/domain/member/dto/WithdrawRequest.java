package io.github.jihu1130.flowchat.domain.member.dto;

import jakarta.validation.constraints.NotBlank;

/** POST /api/me/withdraw — 본인 확인용 현재 비밀번호 */
public record WithdrawRequest(@NotBlank(message = "비밀번호를 입력하세요") String password) {
}
