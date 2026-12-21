package io.github.jihu1130.flowchat.domain.message.dto;

import io.github.jihu1130.flowchat.domain.message.entity.ChatMessage;

import java.time.LocalDateTime;

/**
 * 프론트가 기대하는 형태: { id, roomId, senderId, sender(닉네임), senderProfileImageUrl, content, sentAt }
 * senderId로 "내 메시지"를 구분 (닉네임은 중복될 수 있으므로)
 * sender/senderProfileImageUrl은 조회 시점의 현재 프로필 (닉네임을 바꾸면 이전 메시지에도 새 이름 표시)
 */
public record MessageResponse(Long id, Long roomId, Long senderId, String sender, String senderProfileImageUrl,
                              String content, LocalDateTime sentAt) {

    public static MessageResponse from(ChatMessage message) {
        return new MessageResponse(
                message.getId(),
                message.getRoom().getId(),
                message.getSender().getId(),
                message.getSender().getNickname(),
                message.getSender().getProfileImageUrl(),
                message.getContent(),
                message.getSentAt()
        );
    }
}
