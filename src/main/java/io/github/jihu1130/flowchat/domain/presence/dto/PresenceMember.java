package io.github.jihu1130.flowchat.domain.presence.dto;

/** 방 참여자 한 명과 온라인 여부 */
public record PresenceMember(Long id, String username, String nickname, String profileImageUrl, boolean online) {
}
