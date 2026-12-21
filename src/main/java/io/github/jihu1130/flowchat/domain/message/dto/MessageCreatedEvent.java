package io.github.jihu1130.flowchat.domain.message.dto;

/**
 * 새 메시지가 생겼다는 가벼운 알림. /topic/rooms (방 목록 채널)로 모두에게 전송.
 * 내용은 담지 않음 → 지금 보고 있지 않은 방의 안 읽은 수를 올리는 용도
 * { "type": "MESSAGE_CREATED", "roomId": 1, "messageId": 42, "senderId": 3 }
 */
public record MessageCreatedEvent(String type, Long roomId, Long messageId, Long senderId) {

    public static MessageCreatedEvent of(MessageResponse message) {
        return new MessageCreatedEvent("MESSAGE_CREATED", message.roomId(), message.id(), message.senderId());
    }
}
