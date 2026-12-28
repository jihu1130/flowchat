package io.github.jihu1130.flowchat.domain.room.controller;

import io.github.jihu1130.flowchat.domain.member.dto.MemberSummary;
import io.github.jihu1130.flowchat.domain.read.service.ReadStatusService;
import io.github.jihu1130.flowchat.domain.room.dto.*;
import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import io.github.jihu1130.flowchat.domain.room.service.ChatRoomService;
import io.github.jihu1130.flowchat.domain.room.service.ChatRoomService.MembershipChange;
import io.github.jihu1130.flowchat.domain.room.service.RoomAccessService;
import io.github.jihu1130.flowchat.global.config.RoomSubscriptionGuard;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;

import java.util.Collection;
import java.util.List;

/**
 * 채팅방 API.
 * 목록 변경 알림은 관계있는 사람에게만 /user/queue/rooms 로 보냄 (다른 사람은 방이 있는지도 모름).
 */
@RestController
@RequestMapping("/api/rooms")
@RequiredArgsConstructor
public class ChatRoomApiController {

    public static final String USER_ROOM_QUEUE = "/queue/rooms";

    private final ChatRoomService chatRoomService;
    private final RoomAccessService roomAccessService;
    private final SimpMessagingTemplate messagingTemplate;
    private final RoomSubscriptionGuard subscriptionGuard;
    private final ReadStatusService readStatusService;

    /** 내 채팅 목록 (최근 대화 순): 참여한 단체방 + 내 1:1 방, 방마다 내 안 읽은 메시지 수와 마지막 메시지 */
    @GetMapping
    public List<RoomResponse> list(@AuthenticationPrincipal UserDetails user) {
        return user == null ? chatRoomService.findAll() : chatRoomService.findAll(user.getUsername());
    }

    /** 둘러보기: 아직 참여하지 않은 공개 방 (이름 검색). 메시지는 참여해야 볼 수 있음 */
    @GetMapping("/public")
    public List<PublicRoomResponse> browse(@RequestParam(name = "query", required = false) String query,
                                           @AuthenticationPrincipal UserDetails user) {
        return chatRoomService.browse(requireLogin(user), query);
    }

    /** 단체방 만들기 (공개/비공개, 친구 초대 함께 가능). 초대된 친구 목록에도 바로 나타남 */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RoomResponse create(@Valid @RequestBody RoomCreateRequest request,
                               @AuthenticationPrincipal UserDetails user) {
        String username = requireLogin(user);
        var created = chatRoomService.create(request, username);
        RoomEvent event = RoomEvent.created(created.room(), created.actorId());
        notify(created.invitedUsernames(), event);
        notify(List.of(username), event); // 내 다른 탭
        return created.room();
    }

    /** 단체방 이름 바꾸기 (방장만) → 참여자 모두의 화면에서 이름이 바로 바뀜 */
    @PatchMapping("/{roomId}")
    public RoomResponse rename(@PathVariable("roomId") Long roomId, @Valid @RequestBody RoomRenameRequest request,
                               @AuthenticationPrincipal UserDetails user) {
        var renamed = chatRoomService.rename(roomId, requireLogin(user), request.name());
        notify(renamed.participantUsernames(),
                RoomEvent.renamed(roomId, renamed.room().name(), renamed.actorId()));
        return renamed.room();
    }

    /** 공개 ↔ 비공개 바꾸기 (방장만) → 참여자 모두에게 ROOM_VISIBILITY_CHANGED */
    @PutMapping("/{roomId}/visibility")
    public RoomResponse changeVisibility(@PathVariable("roomId") Long roomId, @Valid @RequestBody RoomVisibilityRequest request,
                                         @AuthenticationPrincipal UserDetails user) {
        var result = chatRoomService.changeVisibility(roomId, requireLogin(user), request.visibility());
        if (result.changed()) {
            if (request.visibility() == ChatRoom.Visibility.PRIVATE) {
                subscriptionGuard.revokeOutsiders(roomId, result.participantUsernames()); // 참여 없이 보던 관리자
            }
            notify(result.participantUsernames(),
                    RoomEvent.visibilityChanged(roomId, result.room().visibility(), result.actorId()));
        }
        return result.room();
    }

    /** 공개 방 참여 → 내 목록에 추가, 기존 참여자에게 인원 변경 알림 */
    @PostMapping("/{roomId}/join")
    public RoomResponse join(@PathVariable("roomId") Long roomId, @AuthenticationPrincipal UserDetails user) {
        MembershipChange change = chatRoomService.join(roomId, requireLogin(user));
        if (!change.added().isEmpty()) {
            notifyAdded(change);
        }
        return change.room();
    }

    /** 방 참여자 목록 (방장 표시) */
    @GetMapping("/{roomId}/members")
    public List<RoomMemberResponse> members(@PathVariable("roomId") Long roomId, @AuthenticationPrincipal UserDetails user) {
        roomAccessService.requireAccess(roomId, requireLogin(user));
        return chatRoomService.members(roomId);
    }

    /** 친구 초대 (참여자 누구나, 내 친구만) */
    @PostMapping("/{roomId}/members")
    public RoomResponse invite(@PathVariable("roomId") Long roomId, @Valid @RequestBody InviteRequest request,
                               @AuthenticationPrincipal UserDetails user) {
        MembershipChange change = chatRoomService.invite(roomId, requireLogin(user), request.friendIds());
        if (!change.added().isEmpty()) {
            notifyAdded(change);
        }
        return change.room();
    }

    /** 내보내져 스스로 다시 참여할 수 없는 사람들 (방장만) */
    @GetMapping("/{roomId}/bans")
    public List<MemberSummary> bans(@PathVariable("roomId") Long roomId, @AuthenticationPrincipal UserDetails user) {
        return chatRoomService.bans(roomId, requireLogin(user));
    }

    /** 다시 참여할 수 있게 풀기 (방장만) */
    @DeleteMapping("/{roomId}/bans/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unban(@PathVariable("roomId") Long roomId, @PathVariable("memberId") Long memberId,
                      @AuthenticationPrincipal UserDetails user) {
        chatRoomService.unban(roomId, requireLogin(user), memberId);
    }

    /** 방장이 참여자 내보내기 → 그 사람 목록에서 방이 사라지고 실시간 메시지도 끊김 */
    @DeleteMapping("/{roomId}/members/{memberId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void kick(@PathVariable("roomId") Long roomId, @PathVariable("memberId") Long memberId,
                     @AuthenticationPrincipal UserDetails user) {
        removed(chatRoomService.kick(roomId, requireLogin(user), memberId));
    }

    /** 방장 넘기기 (방장만, 참여자에게만) → 참여자 모두에게 MEMBERS_CHANGED (ownerId = 새 방장) */
    @PutMapping("/{roomId}/owner")
    public RoomResponse changeOwner(@PathVariable("roomId") Long roomId, @Valid @RequestBody OwnerChangeRequest request,
                                    @AuthenticationPrincipal UserDetails user) {
        MembershipChange change = chatRoomService.changeOwner(roomId, requireLogin(user), request.memberId());
        notifyMembersChanged(change);
        return change.room();
    }

    /** 방 나가기 (마지막 사람이 나가면 방 삭제, 방장이 나가면 다음 사람이 방장) */
    @PostMapping("/{roomId}/leave")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void leave(@PathVariable("roomId") Long roomId, @AuthenticationPrincipal UserDetails user) {
        removed(chatRoomService.leave(roomId, requireLogin(user)));
    }

    /**
     * 목록의 X: 1:1 방·단체방 모두 내 목록에서만 숨김 (다른 사람에게는 변화·알림 없음). 204.
     * 나에게만 ROOM_REMOVED(actorId = 나) → 내 다른 탭에서도 목록에서 빠짐. 새 메시지가 오면 다시 보임
     */
    @PostMapping("/{roomId}/hide")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void hide(@PathVariable("roomId") Long roomId, @AuthenticationPrincipal UserDetails user) {
        var hidden = chatRoomService.hide(roomId, requireLogin(user));
        notify(List.of(hidden.username()), RoomEvent.removed(roomId, hidden.actorId()));
    }

    /**
     * 친구와의 1:1 방 열기. 새로 만들면 201, 이미 있으면 200.
     * 새로 만든 경우 상대 목록에도 바로 나타나도록 상대에게만 알림
     */
    @PostMapping("/direct")
    public ResponseEntity<RoomResponse> openDirect(@Valid @RequestBody DirectRoomRequest request,
                                                   @AuthenticationPrincipal UserDetails user) {
        var result = chatRoomService.openDirect(requireLogin(user), request.friendId());
        if (result.created()) {
            messagingTemplate.convertAndSendToUser(result.partnerUsername(), USER_ROOM_QUEUE,
                    RoomEvent.created(result.forPartner(), result.actorId()));
        }
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.forMe());
    }

    /**
     * 방 삭제 버튼(X). 성공 시 204.
     * - 단체방: 방장(공개 방은 관리자도)만, 방 삭제 + 참여자들에게 ROOM_DELETED
     * - 1:1 방: 내 목록에서만 숨김 (상대는 그대로) + 나에게만 ROOM_REMOVED
     */
    @DeleteMapping("/{roomId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable("roomId") Long roomId, @AuthenticationPrincipal UserDetails user) {
        var deleted = chatRoomService.delete(roomId, requireLogin(user));
        if (deleted.hiddenOnly()) {
            // 1:1 방 숨김: 상대에게는 알리지 않음. 내 다른 탭에서도 목록에서 빠지도록 나에게만 ROOM_REMOVED
            notify(deleted.participantUsernames(), RoomEvent.removed(roomId, deleted.actorId()));
            return;
        }
        notify(deleted.participantUsernames(), RoomEvent.deleted(roomId));
    }

    // ---------- 알림 ----------

    private void removed(MembershipChange change) {
        subscriptionGuard.revoke(change.removed(), change.roomId());
        notify(List.of(change.removed()), RoomEvent.removed(change.roomId(), change.actorId()));
        if (!change.roomDeleted()) {
            notifyMembersChanged(change);
        }
    }

    /** 새로 들어온 사람: 목록에 방 추가 + 참여자들에게 인원 변경, 보고 있는 화면에 새 사람의 읽음 위치 */
    private void notifyAdded(MembershipChange change) {
        notify(change.added(), RoomEvent.created(change.room(), change.actorId()));
        readStatusService.readPositions(change.roomId(), change.added()).forEach(position ->
                messagingTemplate.convertAndSend("/topic/rooms/" + change.roomId() + "/reads", position));
        notifyMembersChanged(change);
    }

    private void notifyMembersChanged(MembershipChange change) {
        notify(change.remaining(), RoomEvent.membersChanged(change.roomId(), change.memberCount(), change.ownerId()));
    }

    private void notify(Collection<String> usernames, RoomEvent event) {
        usernames.forEach(u -> messagingTemplate.convertAndSendToUser(u, USER_ROOM_QUEUE, event));
    }

    /** skip-login 모드처럼 로그인 정보가 없으면 거부 */
    private String requireLogin(UserDetails user) {
        if (user == null) {
            throw new AccessDeniedException("로그인이 필요합니다");
        }
        return user.getUsername();
    }
}
