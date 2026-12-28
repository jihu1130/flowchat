package io.github.jihu1130.flowchat.domain.read.dto;

/**
 * 메시지가 수정·삭제돼 방의 안 읽은 수가 달라졌을 수 있다는 알림. 받는 사람 각자의 /user/queue/rooms 로 전송.
 * { "type": "UNREAD_CHANGED", "roomId": 1, "unreadCount": 2, "mentionCount": 0 }
 * 더하고 빼는 값이 아니라 지금 값 전체 → 프론트는 그대로 바꿔 넣으면 됨
 */
public record UnreadChangedEvent(String type, Long roomId, long unreadCount, long mentionCount) {

    public static UnreadChangedEvent of(Long roomId, long unreadCount, long mentionCount) {
        return new UnreadChangedEvent("UNREAD_CHANGED", roomId, unreadCount, mentionCount);
    }
}
