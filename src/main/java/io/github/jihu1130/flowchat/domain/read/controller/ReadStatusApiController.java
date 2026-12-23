package io.github.jihu1130.flowchat.domain.read.controller;

import io.github.jihu1130.flowchat.domain.read.dto.MarkReadRequest;
import io.github.jihu1130.flowchat.domain.read.dto.ReadPosition;
import io.github.jihu1130.flowchat.domain.read.service.ReadStatusService;
import io.github.jihu1130.flowchat.domain.room.service.RoomAccessService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 읽음 처리 + 읽음 표시.
 * 읽은 위치가 바뀌면 그 방을 보고 있는 사람들에게 /topic/rooms/{roomId}/reads 로 알림
 * → 보낸 사람 화면의 "읽음"(1:1) / 안 읽은 사람 수(단체방)가 바로 바뀜
 */
@RestController
@RequiredArgsConstructor
public class ReadStatusApiController {

    private final ReadStatusService readStatusService;
    private final RoomAccessService roomAccessService;
    private final SimpMessagingTemplate messagingTemplate;

    /** 이 방에서 messageId까지 읽음 처리 → 방 목록의 unreadCount가 줄고, 상대 화면에 읽음 표시. 성공 시 204 */
    @PutMapping("/api/rooms/{roomId}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markRead(@PathVariable("roomId") Long roomId,
                         @Valid @RequestBody MarkReadRequest request,
                         @AuthenticationPrincipal UserDetails user) {
        ReadPosition position = readStatusService.markRead(requireLogin(user), roomId, request.messageId());
        messagingTemplate.convertAndSend("/topic/rooms/" + roomId + "/reads", position);
    }

    /** 방 참여자 모두의 읽음 위치 [{ roomId, memberId, lastReadMessageId }] (아직 안 읽었으면 0) */
    @GetMapping("/api/rooms/{roomId}/reads")
    public List<ReadPosition> reads(@PathVariable("roomId") Long roomId, @AuthenticationPrincipal UserDetails user) {
        roomAccessService.requireAccess(roomId, requireLogin(user));
        return readStatusService.readPositions(roomId);
    }

    private static String requireLogin(UserDetails user) {
        if (user == null) {
            throw new AccessDeniedException("로그인이 필요합니다");
        }
        return user.getUsername();
    }
}
