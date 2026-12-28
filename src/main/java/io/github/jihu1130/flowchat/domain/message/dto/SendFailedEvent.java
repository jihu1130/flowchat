package io.github.jihu1130.flowchat.domain.message.dto;

/** 보낸 메시지가 저장되지 않음 → 보낸 화면에만 /user/queue/errors 로 알림 */
public record SendFailedEvent(String type, Long roomId, String message) {

    public static SendFailedEvent of(Long roomId, String message) {
        return new SendFailedEvent("SEND_FAILED", roomId, message);
    }
}
