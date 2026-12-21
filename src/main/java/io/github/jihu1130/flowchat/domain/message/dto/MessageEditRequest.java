package io.github.jihu1130.flowchat.domain.message.dto;

/** PATCH /api/rooms/{roomId}/messages/{messageId} — 길이/빈 값 검사는 서비스에서 (보내기와 같은 규칙) */
public record MessageEditRequest(String content) {
}
