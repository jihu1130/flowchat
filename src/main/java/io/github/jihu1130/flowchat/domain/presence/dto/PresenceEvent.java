package io.github.jihu1130.flowchat.domain.presence.dto;

/** /topic/rooms/{roomId}/presence: 이 방 참여자 한 명이 온라인/오프라인이 됨. type = ONLINE | OFFLINE */
public record PresenceEvent(String type, Long roomId, Long memberId) {
}
