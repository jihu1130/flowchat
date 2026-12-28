package io.github.jihu1130.flowchat.domain.block.controller;

import io.github.jihu1130.flowchat.domain.block.dto.BlockRequest;
import io.github.jihu1130.flowchat.domain.block.service.BlockService;
import io.github.jihu1130.flowchat.domain.friend.service.FriendService.Notice;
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

/** 사용자 차단 / 해제 / 목록. 상대에게는 차단됐다고 알리지 않음 */
@RestController
@RequestMapping("/api/blocks")
@RequiredArgsConstructor
public class BlockApiController {

    private final BlockService blockService;
    private final SimpMessagingTemplate messagingTemplate;

    @GetMapping
    public List<MemberSummary> list(@AuthenticationPrincipal UserDetails user) {
        return blockService.blocked(me(user));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void block(@Valid @RequestBody BlockRequest request, @AuthenticationPrincipal UserDetails user) {
        notify(blockService.block(me(user), request.memberId()));
    }

    @DeleteMapping("/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unblock(@PathVariable("memberId") Long memberId, @AuthenticationPrincipal UserDetails user) {
        notify(blockService.unblock(me(user), memberId));
    }

    private void notify(List<Notice> notices) {
        notices.forEach(n -> messagingTemplate.convertAndSendToUser(n.toUsername(), "/queue/friends", n.event()));
    }

    private String me(UserDetails user) {
        if (user == null) {
            throw new AccessDeniedException("로그인이 필요합니다");
        }
        return user.getUsername();
    }
}
