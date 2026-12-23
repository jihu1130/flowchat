package io.github.jihu1130.flowchat.domain.admin.dto;

import io.github.jihu1130.flowchat.domain.member.entity.Role;
import jakarta.validation.constraints.NotNull;

public record RoleChangeRequest(@NotNull(message = "권한을 선택하세요") Role role) {
}
