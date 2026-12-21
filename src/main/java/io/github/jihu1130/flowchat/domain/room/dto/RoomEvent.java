package io.github.jihu1130.flowchat.domain.room.dto;

/**
 * 채팅방 목록 변경 알림. /topic/rooms 구독자 전원에게 전송.
 * - 생성: { "type": "ROOM_CREATED", "roomId": 1, "room": { id, name, ownerId, createdAt } }
 * - 삭제: { "type": "ROOM_DELETED", "roomId": 1, "room": null }
 */
public record RoomEvent(String type, Long roomId, RoomResponse room) {

    public static RoomEvent created(RoomResponse room) {
        return new RoomEvent("ROOM_CREATED", room.id(), room);
    }

    public static RoomEvent deleted(Long roomId) {
        return new RoomEvent("ROOM_DELETED", roomId, null);
    }
}
