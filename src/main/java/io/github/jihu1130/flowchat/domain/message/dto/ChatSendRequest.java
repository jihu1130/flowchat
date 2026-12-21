package io.github.jihu1130.flowchat.domain.message.dto;

/**
 * 프론트가 /app/chat.send 로 보내는 값.
 * 프론트는 sender도 보내지만 서버는 무시하고 로그인 정보(Principal)로 보낸 사람을 정함 → 사칭 방지
 */
public record ChatSendRequest(Long roomId, String content) {
}
