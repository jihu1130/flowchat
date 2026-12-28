package io.github.jihu1130.flowchat.domain.message.dto;

/**
 * 메시지가 수정·삭제돼 방 목록에 보일 마지막 메시지가 바뀌었을 수 있다는 알림. 받는 사람 각자의 /user/queue/rooms 로 전송.
 * { "type": "LAST_MESSAGE_CHANGED", "roomId": 1, "lastMessage": { ... } }
 * lastMessage는 받는 사람 기준의 지금 값 (보일 메시지가 없으면 null) → 프론트는 그대로 바꿔 넣으면 됨
 */
public record LastMessageChangedEvent(String type, Long roomId, LastMessage lastMessage) {

    public static LastMessageChangedEvent of(Long roomId, LastMessage lastMessage) {
        return new LastMessageChangedEvent("LAST_MESSAGE_CHANGED", roomId, lastMessage);
    }
}
