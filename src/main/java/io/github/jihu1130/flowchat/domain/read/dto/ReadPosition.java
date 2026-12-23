package io.github.jihu1130.flowchat.domain.read.dto;

/**
 * 한 사람이 이 방에서 어디까지 읽었는지 (읽음 표시용).
 * lastReadMessageId 이하 id의 메시지는 그 사람이 읽은 것. 아직 안 읽었으면 0
 */
public record ReadPosition(Long roomId, Long memberId, long lastReadMessageId) {
}
