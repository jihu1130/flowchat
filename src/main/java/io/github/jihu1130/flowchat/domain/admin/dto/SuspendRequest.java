package io.github.jihu1130.flowchat.domain.admin.dto;

/** suspended=true 정지, false 해제 */
public record SuspendRequest(boolean suspended) {
}
