package io.github.jihu1130.flowchat.domain.room.dto;

/**
 * 방이 삭제됐을 때 /topic/rooms/{roomId} 구독자에게 보내는 알림.
 * 일반 메시지와 구분하도록 type 필드를 둠 → { "type": "ROOM_DELETED", "roomId": 1 }
 */
public record RoomDeletedEvent(String type, Long roomId) {

    public static RoomDeletedEvent of(Long roomId) {
        return new RoomDeletedEvent("ROOM_DELETED", roomId);
    }
}
