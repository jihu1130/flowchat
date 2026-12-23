package io.github.jihu1130.flowchat.domain.room.dto;

import java.time.LocalDateTime;

/** 둘러보기에 보이는 공개 방 (참여 전이라 메시지 내용은 없음) */
public record PublicRoomResponse(Long id, String name, long memberCount, String ownerNickname, LocalDateTime createdAt) {
}
