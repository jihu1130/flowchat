package io.github.jihu1130.flowchat.domain.message.dto;

/**
 * 메시지 수정/삭제 알림 → /topic/rooms/{roomId} (새 메시지와 같은 경로)
 * 새 메시지에는 type이 없고, 이 알림에는 type이 있어서 프론트가 구분
 * { "type": "MESSAGE_UPDATED" | "MESSAGE_DELETED", "message": { ...MessageResponse... } }
 */
public record MessageChangedEvent(String type, MessageResponse message) {

    public static MessageChangedEvent updated(MessageResponse m) {
        return new MessageChangedEvent("MESSAGE_UPDATED", m);
    }

    public static MessageChangedEvent deleted(MessageResponse m) {
        return new MessageChangedEvent("MESSAGE_DELETED", m);
    }
}
