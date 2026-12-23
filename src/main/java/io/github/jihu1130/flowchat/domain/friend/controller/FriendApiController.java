package io.github.jihu1130.flowchat.domain.friend.controller;

import io.github.jihu1130.flowchat.domain.friend.dto.FriendDtos.*;
import io.github.jihu1130.flowchat.domain.friend.service.FriendService;
import io.github.jihu1130.flowchat.domain.member.dto.MemberSummary;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 친구 검색/요청/수락/거절/삭제. 변화는 상대에게 /user/queue/friends 로 실시간 알림 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class FriendApiController {

    private final FriendService friendService;
    private final SimpMessagingTemplate messagingTemplate;

    /** 아이디로 회원 찾기: 비슷한 순 최대 20명 (결과 없으면 빈 목록) */
    @GetMapping("/members/search")
    public List<MemberSearchResponse> search(@RequestParam("query") String query, @AuthenticationPrincipal UserDetails user) {
        return friendService.search(me(user), query);
    }

    @GetMapping("/friends")
    public List<MemberSummary> friends(@AuthenticationPrincipal UserDetails user) {
        return friendService.friends(me(user));
    }

    @GetMapping("/friends/requests")
    public FriendRequestsResponse requests(@AuthenticationPrincipal UserDetails user) {
        return friendService.requests(me(user));
    }

    /** 친구 요청 (상대가 이미 나에게 요청했다면 바로 친구가 됨) */
    @PostMapping("/friends/requests")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void sendRequest(@Valid @RequestBody FriendRequestCreate request, @AuthenticationPrincipal UserDetails user) {
        notify(friendService.sendRequest(me(user), request.username()));
    }

    @PostMapping("/friends/requests/{requestId}/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void accept(@PathVariable("requestId") Long requestId, @AuthenticationPrincipal UserDetails user) {
        notify(friendService.accept(me(user), requestId));
    }

    /** 받은 요청 거절 / 보낸 요청 취소 */
    @DeleteMapping("/friends/requests/{requestId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decline(@PathVariable("requestId") Long requestId, @AuthenticationPrincipal UserDetails user) {
        notify(friendService.decline(me(user), requestId));
    }

    /** 친구 끊기 */
    @DeleteMapping("/friends/{friendId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@PathVariable("friendId") Long friendId, @AuthenticationPrincipal UserDetails user) {
        notify(friendService.remove(me(user), friendId));
    }

    private void notify(FriendService.Notice notice) {
        messagingTemplate.convertAndSendToUser(notice.toUsername(), "/queue/friends", notice.event());
    }

    private String me(UserDetails user) {
        if (user == null) {
            throw new AccessDeniedException("로그인이 필요합니다");
        }
        return user.getUsername();
    }
}
