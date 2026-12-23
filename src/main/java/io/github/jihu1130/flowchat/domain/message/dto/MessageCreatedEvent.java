package io.github.jihu1130.flowchat.domain.message.dto;

import java.util.List;

/**
 * 새 메시지가 생겼다는 가벼운 알림. 방 참여자 각자의 /user/queue/rooms 로 전송 (MessageBroadcaster).
 * 내용은 담지 않음 → 지금 보고 있지 않은 방의 안 읽은 수를 올리는 용도
 * { "type": "MESSAGE_CREATED", "roomId": 1, "messageId": 42, "senderId": 3, "mentionedIds": [5] }
 * mentionedIds: 이 메시지에서 멘션된 회원 id → 내 id가 있으면 "나를 멘션함" 표시·알림
 */
public record MessageCreatedEvent(String type, Long roomId, Long messageId, Long senderId, List<Long> mentionedIds) {

    public static MessageCreatedEvent of(MessageResponse message) {
        return new MessageCreatedEvent("MESSAGE_CREATED", message.roomId(), message.id(), message.senderId(),
                message.mentions().stream().map(MessageResponse.MentionedMember::id).toList());
    }
}
