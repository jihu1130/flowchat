package io.github.jihu1130.flowchat.domain.room.service;

import lombok.Getter;
import org.springframework.security.access.AccessDeniedException;

/** 1:1 방에 메시지를 보낼 수 없음 (차단, 탈퇴한 상대). REST는 403, STOMP는 /user/queue/errors 로 알림 */
@Getter
public class SendBlockedException extends AccessDeniedException {

    private final Long roomId;

    public SendBlockedException(Long roomId, String message) {
        super(message);
        this.roomId = roomId;
    }
}
