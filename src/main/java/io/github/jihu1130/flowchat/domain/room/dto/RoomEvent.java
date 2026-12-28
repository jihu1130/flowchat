package io.github.jihu1130.flowchat.domain.room.dto;

/**
 * 채팅 목록 변경 알림. 방 참여자에게만 /user/queue/rooms 로 전송 (다른 사람은 방이 있는지도 모름).
 * - ROOM_CREATED:    내 목록에 방이 생김 (만들었거나, 초대받았거나, 참여함)  room = 방 정보
 * - ROOM_DELETED:    방이 삭제됨
 * - ROOM_REMOVED:    내가 방에서 나갔거나 내보내짐 → 내 목록에서 빼고, 보고 있었다면 닫기
 * - MEMBERS_CHANGED: 참여자가 바뀜  memberCount, ownerId = 바뀐 값
 * - ROOM_RENAMED:    방장이 방 이름을 바꿈  name = 새 이름
 * - ROOM_VISIBILITY_CHANGED: 방장이 공개 여부를 바꿈  visibility = PUBLIC | PRIVATE
 * - PARTNER_WITHDRAWN: 1:1 방 상대가 탈퇴함  room = 바뀐 방 정보 (partner, sendDisabled만 가져다 쓰면 됨)
 * actorId: 이 일을 한 회원 (내가 한 일이면 프론트가 "초대됐어요" 같은 안내를 띄우지 않음)
 */
public record RoomEvent(String type, Long roomId, RoomResponse room, Long memberCount, Long ownerId, Long actorId,
                        String name, String visibility) {

    public static RoomEvent created(RoomResponse room, Long actorId) {
        return new RoomEvent("ROOM_CREATED", room.id(), room, null, null, actorId, null, null);
    }

    public static RoomEvent deleted(Long roomId) {
        return new RoomEvent("ROOM_DELETED", roomId, null, null, null, null, null, null);
    }

    public static RoomEvent removed(Long roomId, Long actorId) {
        return new RoomEvent("ROOM_REMOVED", roomId, null, null, null, actorId, null, null);
    }

    public static RoomEvent membersChanged(Long roomId, long memberCount, Long ownerId) {
        return new RoomEvent("MEMBERS_CHANGED", roomId, null, memberCount, ownerId, null, null, null);
    }

    public static RoomEvent partnerWithdrawn(RoomResponse room) {
        return new RoomEvent("PARTNER_WITHDRAWN", room.id(), room, null, null, null, null, null);
    }

    public static RoomEvent renamed(Long roomId, String name, Long actorId) {
        return new RoomEvent("ROOM_RENAMED", roomId, null, null, null, actorId, name, null);
    }

    public static RoomEvent visibilityChanged(Long roomId, String visibility, Long actorId) {
        return new RoomEvent("ROOM_VISIBILITY_CHANGED", roomId, null, null, null, actorId, null, visibility);
    }
}
