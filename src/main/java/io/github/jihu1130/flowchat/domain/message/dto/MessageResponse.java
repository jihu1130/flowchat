package io.github.jihu1130.flowchat.domain.message.dto;

import io.github.jihu1130.flowchat.domain.message.entity.ChatMessage;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 프론트가 기대하는 형태:
 * { id, roomId, senderId, sender(닉네임), senderProfileImageUrl, content, sentAt, editedAt, deleted, attachment }
 * - senderId로 "내 메시지"를 구분 (닉네임은 중복될 수 있으므로)
 * - sender/senderProfileImageUrl은 조회 시점의 현재 프로필
 * - editedAt: 수정한 적 있으면 시각 ("(수정됨)" 표시), deleted: 삭제됨 (content는 빈 문자열, attachment는 null)
 * - attachment: 파일 메시지면 { type: IMAGE|FILE, name, size, url } (url은 방 참여자만 열 수 있음)
 * - mentions: 글의 @아이디 중 실제로 멘션된 그 방 참여자 [{ id, username, nickname }] (없으면 빈 배열)
 */
public record MessageResponse(Long id, Long roomId, Long senderId, String sender, String senderProfileImageUrl,
                              String content, LocalDateTime sentAt, LocalDateTime editedAt, boolean deleted,
                              AttachmentResponse attachment, List<MentionedMember> mentions) {

    public record MentionedMember(Long id, String username, String nickname) {
    }

    public record AttachmentResponse(String type, String name, long size, String url) {
    }

    public static String attachmentUrl(Long roomId, Long messageId) {
        return "/api/rooms/" + roomId + "/messages/" + messageId + "/attachment";
    }

    public static MessageResponse from(ChatMessage message) {
        Long roomId = message.getRoom().getId();
        AttachmentResponse attachment = message.isDeleted() || !message.hasAttachment() ? null
                : new AttachmentResponse(message.getAttachment().getType().name(),
                        message.getAttachment().getOriginalName(), message.getAttachment().getSize(),
                        attachmentUrl(roomId, message.getId()));
        return new MessageResponse(
                message.getId(),
                roomId,
                message.getSender().getId(),
                message.getSender().getNickname(),
                message.getSender().getProfileImageUrl(),
                message.isDeleted() ? "" : message.getContent(),
                message.getSentAt(),
                message.getEditedAt(),
                message.isDeleted(),
                attachment,
                message.isDeleted() ? List.of() : message.getMentions().stream()
                        .map(m -> new MentionedMember(m.getId(), m.getUsername(), m.getNickname()))
                        .toList()
        );
    }
}
