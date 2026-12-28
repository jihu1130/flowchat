package io.github.jihu1130.flowchat.domain.member.controller;

import io.github.jihu1130.flowchat.domain.admin.SessionKicker;
import io.github.jihu1130.flowchat.domain.member.dto.WithdrawRequest;
import io.github.jihu1130.flowchat.domain.member.service.WithdrawalService;
import io.github.jihu1130.flowchat.domain.presence.dto.PresenceEvent;
import io.github.jihu1130.flowchat.domain.room.controller.ChatRoomApiController;
import io.github.jihu1130.flowchat.domain.room.dto.RoomEvent;
import io.github.jihu1130.flowchat.global.security.PasswordAttemptLimiter;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 회원 탈퇴 → 모든 로그인을 끊고, 친구·같은 방 사람들의 화면을 갱신 */
@RestController
@RequiredArgsConstructor
public class WithdrawalApiController {

    private final WithdrawalService withdrawalService;
    private final SessionKicker sessionKicker;
    private final PasswordAttemptLimiter attemptLimiter;
    private final SimpMessagingTemplate messagingTemplate;

    @PostMapping("/api/me/withdraw")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@Valid @RequestBody WithdrawRequest request, @AuthenticationPrincipal UserDetails user,
                         HttpSession session) {
        if (user == null) {
            throw new AccessDeniedException("로그인이 필요합니다");
        }
        String key = PasswordAttemptLimiter.confirmKey(user.getUsername());
        attemptLimiter.requireAttempt(key);
        var result = withdrawalService.withdraw(user.getUsername(), request.password());
        attemptLimiter.succeeded(key);
        sessionKicker.kick(user.getUsername(), "탈퇴했습니다");
        session.invalidate();

        result.friendNotices().forEach(n -> messagingTemplate.convertAndSendToUser(n.toUsername(), "/queue/friends", n.event()));
        result.leftRooms().forEach(change -> change.remaining().forEach(u ->
                messagingTemplate.convertAndSendToUser(u, ChatRoomApiController.USER_ROOM_QUEUE,
                        RoomEvent.membersChanged(change.roomId(), change.memberCount(), change.ownerId()))));
        result.partnerRooms().forEach((partner, room) -> {
            messagingTemplate.convertAndSendToUser(partner, ChatRoomApiController.USER_ROOM_QUEUE, RoomEvent.partnerWithdrawn(room));
            messagingTemplate.convertAndSend("/topic/rooms/" + room.id() + "/presence",
                    new PresenceEvent("OFFLINE", room.id(), result.memberId()));
        });
    }
}
