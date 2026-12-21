package io.github.jihu1130.flowchat.domain.message.dto;

import io.github.jihu1130.flowchat.domain.message.entity.ChatMessage;

import java.time.LocalDateTime;

/**
 * 프론트가 기대하는 형태:
 * { id, roomId, senderId, sender(닉네임), senderProfileImageUrl, content, sentAt, editedAt, deleted }
 * - senderId로 "내 메시지"를 구분 (닉네임은 중복될 수 있으므로)
 * - sender/senderProfileImageUrl은 조회 시점의 현재 프로필
 * - editedAt: 수정한 적 있으면 시각 ("(수정됨)" 표시), deleted: 삭제됨 (content는 빈 문자열)
 */
public record MessageResponse(Long id, Long roomId, Long senderId, String sender, String senderProfileImageUrl,
                              String content, LocalDateTime sentAt, LocalDateTime editedAt, boolean deleted) {

    public static MessageResponse from(ChatMessage message) {
        return new MessageResponse(
                message.getId(),
                message.getRoom().getId(),
                message.getSender().getId(),
                message.getSender().getNickname(),
                message.getSender().getProfileImageUrl(),
                message.isDeleted() ? "" : message.getContent(),
                message.getSentAt(),
                message.getEditedAt(),
                message.isDeleted()
        );
    }
}
