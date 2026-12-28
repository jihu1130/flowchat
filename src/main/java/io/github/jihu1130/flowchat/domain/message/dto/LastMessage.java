package io.github.jihu1130.flowchat.domain.message.dto;

import io.github.jihu1130.flowchat.domain.message.entity.ChatMessage;

import java.time.LocalDateTime;

/**
 * 방 목록에 보여 줄 마지막 메시지.
 * preview: 글 앞부분 (줄바꿈은 공백으로, 최대 100자). 설명 없는 파일 메시지면 빈 문자열
 * attachmentType: IMAGE / FILE (첨부가 없으면 null) → preview가 비었으면 "사진" / "파일"로 표시
 */
public record LastMessage(Long id, Long senderId, String sender, String preview, String attachmentType,
                          LocalDateTime sentAt) {

    public static final int PREVIEW_LENGTH = 100;

    public static LastMessage from(ChatMessage m) {
        return new LastMessage(m.getId(), m.getSender().getId(), m.getSender().getNickname(), preview(m.getContent()),
                m.hasAttachment() ? m.getAttachment().getType().name() : null, m.getSentAt());
    }

    public static LastMessage from(MessageResponse m) {
        return new LastMessage(m.id(), m.senderId(), m.sender(), preview(m.content()),
                m.attachment() == null ? null : m.attachment().type(), m.sentAt());
    }

    private static String preview(String content) {
        String line = content.replaceAll("\\s+", " ").strip();
        if (line.codePointCount(0, line.length()) <= PREVIEW_LENGTH) {
            return line;
        }
        return line.substring(0, line.offsetByCodePoints(0, PREVIEW_LENGTH)); // 이모지가 반으로 잘리지 않게
    }
}
