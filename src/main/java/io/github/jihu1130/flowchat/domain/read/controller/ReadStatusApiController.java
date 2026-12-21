package io.github.jihu1130.flowchat.domain.read.controller;

import io.github.jihu1130.flowchat.domain.read.dto.MarkReadRequest;
import io.github.jihu1130.flowchat.domain.read.service.ReadStatusService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class ReadStatusApiController {

    private final ReadStatusService readStatusService;

    /** 이 방에서 messageId까지 읽음 처리 → 이후 방 목록의 unreadCount가 줄어듦. 성공 시 204 */
    @PutMapping("/api/rooms/{roomId}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markRead(@PathVariable("roomId") Long roomId,
                         @Valid @RequestBody MarkReadRequest request,
                         @AuthenticationPrincipal UserDetails user) {
        if (user == null) {
            throw new AccessDeniedException("로그인이 필요합니다");
        }
        readStatusService.markRead(user.getUsername(), roomId, request.messageId());
    }
}
