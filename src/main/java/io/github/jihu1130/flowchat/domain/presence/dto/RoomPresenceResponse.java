package io.github.jihu1130.flowchat.domain.presence.dto;

import java.util.List;

/** GET /api/rooms/{roomId}/presence: 온라인 인원 / 전체 인원 + 참여자 목록 (온라인 먼저) */
public record RoomPresenceResponse(Long roomId, long onlineCount, long total, List<PresenceMember> members) {
}
