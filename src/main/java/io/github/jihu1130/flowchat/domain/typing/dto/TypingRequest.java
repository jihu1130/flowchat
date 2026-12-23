package io.github.jihu1130.flowchat.domain.typing.dto;

/** 프론트가 /app/chat.typing 으로 보내는 값. typing=false면 입력 멈춤 */
public record TypingRequest(Long roomId, boolean typing) {
}
