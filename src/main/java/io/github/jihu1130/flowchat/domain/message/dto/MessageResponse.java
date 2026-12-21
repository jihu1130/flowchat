package io.github.jihu1130.flowchat.domain.message.dto;

import io.github.jihu1130.flowchat.domain.message.entity.ChatMessage;

import java.time.LocalDateTime;

/**
 * 프론트가 기대하는 형태: { id, roomId, senderId, sender(닉네임), content, sentAt }
 * senderId로 "내 메시지"를 구분 (닉네임은 중복될 수 있으므로)
 */
public record MessageResponse(Long id, Long roomId, Long senderId, String sender, String content, LocalDateTime sentAt) {

    public static MessageResponse from(ChatMessage message) {
        return new MessageResponse(
                message.getId(),
                message.getRoom().getId(),
                message.getSender().getId(),
                message.getSender().getNickname(),
                message.getContent(),
                message.getSentAt()
        );
    }
}
