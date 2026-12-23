package io.github.jihu1130.flowchat.domain.typing.dto;

/** /topic/rooms/{roomId}/typing 구독자에게 보내는 "누가 입력 중" 알림 (DB 저장 안 함) */
public record TypingEvent(Long roomId, Long memberId, String nickname, boolean typing) {
}
