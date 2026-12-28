package io.github.jihu1130.flowchat.domain.room.service;

import io.github.jihu1130.flowchat.domain.block.repository.MemberBlockRepository;
import io.github.jihu1130.flowchat.domain.friend.service.FriendService;
import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.message.repository.ChatMessageRepository;
import io.github.jihu1130.flowchat.domain.message.repository.HiddenMessageRepository;
import io.github.jihu1130.flowchat.domain.message.service.AttachmentStorage;
import io.github.jihu1130.flowchat.domain.message.dto.LastMessage;
import io.github.jihu1130.flowchat.domain.message.service.LastMessageService;
import io.github.jihu1130.flowchat.domain.read.repository.RoomReadStatusRepository;
import io.github.jihu1130.flowchat.domain.read.service.ReadStatusService;
import io.github.jihu1130.flowchat.domain.member.dto.MemberSummary;
import io.github.jihu1130.flowchat.domain.room.dto.PublicRoomResponse;
import io.github.jihu1130.flowchat.domain.room.dto.RoomCreateRequest;
import io.github.jihu1130.flowchat.domain.room.dto.RoomMemberResponse;
import io.github.jihu1130.flowchat.domain.room.dto.RoomResponse;
import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import io.github.jihu1130.flowchat.domain.room.entity.RoomBan;
import io.github.jihu1130.flowchat.domain.room.entity.RoomMember;
import io.github.jihu1130.flowchat.domain.room.repository.ChatRoomRepository;
import io.github.jihu1130.flowchat.domain.room.repository.RoomBanRepository;
import io.github.jihu1130.flowchat.domain.room.repository.RoomMemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 채팅방: 목록, 만들기(공개/비공개), 둘러보기·참여, 초대, 나가기, 내보내기, 삭제, 1:1 방.
 * 실시간 알림은 컨트롤러에서 결과(누구에게 알릴지)를 보고 보냄.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatRoomService {

    public static final int BROWSE_LIMIT = 50;

    /** 1:1 방 열기 결과: 나/상대 각각 기준의 응답 + 새로 만들었는지 */
    public record DirectRoomResult(RoomResponse forMe, RoomResponse forPartner, String partnerUsername, boolean created,
                                   Long actorId) {
    }

    /** 삭제(또는 1:1 방 숨김) 결과. 알림 대상 = 지우기 전 참여자들 / 숨김이면 나만. hiddenOnly = 1:1 방을 내 목록에서만 숨김 */
    public record DeletedRoom(Long roomId, boolean direct, List<String> participantUsernames, boolean hiddenOnly,
                              Long actorId) {
    }

    /** 단체방 만들기 결과: 방 + 함께 초대된 사람들 */
    public record CreatedRoom(RoomResponse room, List<String> invitedUsernames, Long actorId) {
    }

    /**
     * 참여자 변경 결과 (참여/초대/나가기/내보내기 공통).
     * added: 새로 들어온 사람들, removed: 빠진 사람, remaining: 남은 참여자 (알림 대상), roomDeleted: 마지막 사람이 나가 방이 지워짐
     */
    public record MembershipChange(Long roomId, RoomResponse room, List<String> added, String removed,
                                   List<String> remaining, long memberCount, Long ownerId, boolean roomDeleted,
                                   Long actorId) {
    }

    /** 이름 바꾼 결과. participantUsernames = 알릴 사람들 (이름이 그대로면 비어 있음) */
    public record RenamedRoom(RoomResponse room, List<String> participantUsernames, Long actorId) {
    }

    /** 공개 여부를 바꾼 결과. changed = false면 이미 그 상태라 알리지 않음 */
    public record ChangedVisibility(RoomResponse room, boolean changed, List<String> participantUsernames, Long actorId) {
    }

    private final ChatRoomRepository chatRoomRepository;
    private final RoomMemberRepository roomMemberRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final AttachmentStorage attachmentStorage;
    private final HiddenMessageRepository hiddenMessageRepository;
    private final MemberRepository memberRepository;
    private final RoomReadStatusRepository readStatusRepository;
    private final ReadStatusService readStatusService;
    private final FriendService friendService;
    private final LastMessageService lastMessageService;
    private final MemberBlockRepository blockRepository;
    private final RoomBanRepository banRepository;

    // ---------- 목록 ----------

    /** 로그인 정보가 없을 때(skip-login 개발 모드): 공개 방만 */
    public List<RoomResponse> findAll() {
        List<ChatRoom> rooms = chatRoomRepository.findByTypeAndVisibilityOrderByCreatedAtDesc(
                ChatRoom.Type.GROUP, ChatRoom.Visibility.PUBLIC);
        Map<Long, Long> counts = memberCounts(rooms);
        return rooms.stream().map(r -> RoomResponse.from(r, counts.getOrDefault(r.getId(), 0L))).toList();
    }

    /** 최근에 대화한 방 먼저 (같은 시각이면 나중 메시지, 나중에 만든 방 순) */
    private static final Comparator<RoomResponse> RECENT_FIRST = Comparator
            .comparing(RoomResponse::lastActivityAt)
            .thenComparing(r -> r.lastMessage() == null ? 0L : r.lastMessage().id())
            .thenComparing(RoomResponse::id)
            .reversed();

    /** 내 채팅 목록 (최근 대화 순): 참여한 단체방 + 내 1:1 방 + 방별 안 읽은 수·멘션 수·마지막 메시지 */
    public List<RoomResponse> findAll(String username) {
        Member me = findMember(username);
        List<ChatRoom> rooms = chatRoomRepository.findMine(me.getId());
        Map<Long, Long> unread = readStatusService.unreadCounts(username);
        Map<Long, Long> mentions = readStatusService.unreadMentionCounts(username);
        Map<Long, Long> counts = memberCounts(rooms);
        Set<Long> blocked = blockRepository.findBlockedIds(me.getId());
        Map<Long, LastMessage> last = lastMessageService.lastMessages(me.getId(), rooms.stream().map(ChatRoom::getId).toList());
        return rooms.stream()
                .map(r -> RoomResponse.from(r, me.getId(), counts.getOrDefault(r.getId(), 0L),
                                unread.getOrDefault(r.getId(), 0L), mentions.getOrDefault(r.getId(), 0L))
                        .withLastMessage(last.get(r.getId()))
                        .withBlocked(blocked))
                .sorted(RECENT_FIRST)
                .toList();
    }

    /** 둘러보기: 아직 참여하지 않은 공개 방 (이름 검색, 최신순 최대 50개). 메시지는 보이지 않음 */
    public List<PublicRoomResponse> browse(String username, String query) {
        Member me = findMember(username);
        String q = query == null ? "" : query.trim();
        List<ChatRoom> rooms = chatRoomRepository.findJoinablePublic(me.getId(), q, PageRequest.of(0, BROWSE_LIMIT));
        Map<Long, Long> counts = memberCounts(rooms);
        return rooms.stream()
                .map(r -> new PublicRoomResponse(r.getId(), r.getName(), counts.getOrDefault(r.getId(), 0L),
                        r.getOwner().getNickname(), r.getCreatedAt()))
                .toList();
    }

    /** 참여자 목록 (들어온 순). 방 접근 권한은 컨트롤러에서 먼저 확인 */
    public List<RoomMemberResponse> members(Long roomId) {
        ChatRoom room = findRoom(roomId);
        if (room.isDirect()) {
            return List.of(RoomMemberResponse.of(room.getMemberA(), false, room.getCreatedAt()),
                    RoomMemberResponse.of(room.getMemberB(), false, room.getCreatedAt()));
        }
        return roomMemberRepository.findByRoomIdWithMember(roomId).stream()
                .map(rm -> RoomMemberResponse.of(rm.getMember(), room.isOwnedBy(rm.getMember()), rm.getJoinedAt()))
                .toList();
    }

    // ---------- 만들기 / 참여 / 초대 ----------

    /** 단체방 만들기: 만든 사람이 방장이자 첫 참여자. inviteIds의 친구들도 바로 참여 */
    @Transactional
    public CreatedRoom create(RoomCreateRequest request, String username) {
        Member owner = findMember(username);
        ChatRoom room = chatRoomRepository.save(ChatRoom.create(request.name().trim(), owner, request.visibility()));
        roomMemberRepository.save(new RoomMember(room, owner));
        List<Member> invited = addFriends(room, owner, request.inviteIds());
        long count = 1 + invited.size();
        return new CreatedRoom(RoomResponse.from(room, owner.getId(), count, 0),
                invited.stream().map(Member::getUsername).toList(), owner.getId());
    }

    /**
     * 공개 방 참여 (참여 전 대화는 보이지 않음). 이미 참여했으면 그대로.
     * @throws NoSuchElementException 없는 방, 비공개 방, 1:1 방 (404 — 비공개 방은 있는지도 알리지 않음)
     * @throws AccessDeniedException  이 방에서 내보내진 사람 (403)
     */
    @Transactional
    public MembershipChange join(Long roomId, String username) {
        Member me = findMember(username);
        ChatRoom room = findRoom(roomId);
        if (!room.isPublicGroup()) {
            throw notFound(roomId);
        }
        List<String> added = List.of();
        var existing = roomMemberRepository.findByRoomIdAndMemberId(roomId, me.getId());
        if (existing.isEmpty()) {
            if (banRepository.existsByRoomIdAndMemberId(roomId, me.getId())) {
                throw new AccessDeniedException("방장이 내보낸 방에는 다시 참여할 수 없습니다");
            }
            roomMemberRepository.save(new RoomMember(room, me, historyStartFor(room, me)));
            added = List.of(me.getUsername());
        } else if (existing.get().unhide()) {
            added = List.of(me.getUsername()); // 숨겼던 방에 다시 참여 → 내 목록에 다시 보이게
        }
        return changed(room, me.getId(), added, null, me.getId());
    }

    /**
     * 친구 초대 (방 참여자라면 누구나, 내 친구만). 이미 참여한 사람은 건너뜀.
     * @throws AccessDeniedException 친구가 아닌 사람, 또는 방장만 다시 초대할 수 있는 내보내진 사람이 있음 (403)
     */
    @Transactional
    public MembershipChange invite(Long roomId, String username, List<Long> friendIds) {
        Member me = findMember(username);
        ChatRoom room = requireGroupMember(roomId, me);
        List<Member> invited = addFriends(room, me, friendIds);
        return changed(room, me.getId(), invited.stream().map(Member::getUsername).toList(), null, me.getId());
    }

    // ---------- 이름 바꾸기 ----------

    /**
     * 단체방 이름 바꾸기 (앞뒤 공백 제거).
     * @throws AccessDeniedException 방장이 아님 (403)
     */
    @Transactional
    public RenamedRoom rename(Long roomId, String username, String newName) {
        Member me = findMember(username);
        ChatRoom room = requireGroupMember(roomId, me);
        if (!room.isOwnedBy(me)) {
            throw new AccessDeniedException("방장만 방 이름을 바꿀 수 있습니다");
        }
        String name = newName.trim();
        boolean changed = !name.equals(room.getName());
        room.rename(name);
        return new RenamedRoom(
                RoomResponse.from(room, me.getId(), roomMemberRepository.countByRoomId(roomId), 0),
                changed ? roomMemberRepository.findUsernamesByRoomId(roomId) : List.of(), me.getId());
    }

    // ---------- 공개 / 비공개 전환 ----------

    /**
     * 공개 ↔ 비공개 바꾸기. 참여자는 그대로. 비공개로 바꾸면 둘러보기에서 빠지고 초대로만 들어올 수 있음.
     * 공개로 바꿔도 지금까지의 대화는 새 참여자와 참여하지 않은 관리자에게 보이지 않음.
     * @throws AccessDeniedException 방장이 아님 (403)
     */
    @Transactional
    public ChangedVisibility changeVisibility(Long roomId, String username, ChatRoom.Visibility visibility) {
        Member me = findMember(username);
        ChatRoom room = requireGroupMember(roomId, me);
        if (!room.isOwnedBy(me)) {
            throw new AccessDeniedException("방장만 공개 여부를 바꿀 수 있습니다");
        }
        boolean changed = room.getVisibility() != visibility;
        if (changed) {
            room.changeVisibility(visibility, chatMessageRepository.findLastId(roomId));
        }
        List<String> participants = roomMemberRepository.findUsernamesByRoomId(roomId);
        return new ChangedVisibility(RoomResponse.from(room, me.getId(), participants.size(), 0), changed,
                participants, me.getId());
    }

    // ---------- 방장 넘기기 ----------

    /**
     * 방장을 다른 참여자에게 넘김. 넘긴 사람은 일반 참여자로 남음.
     * @throws AccessDeniedException    방장이 아님 (403)
     * @throws IllegalArgumentException 이미 방장인 나 자신 (400)
     * @throws NoSuchElementException   이 방의 참여자가 아님 (404)
     */
    @Transactional
    public MembershipChange changeOwner(Long roomId, String username, Long newOwnerId) {
        Member me = findMember(username);
        ChatRoom room = requireGroupMember(roomId, me);
        if (!room.isOwnedBy(me)) {
            throw new AccessDeniedException("방장만 방장을 넘길 수 있습니다");
        }
        if (me.getId().equals(newOwnerId)) {
            throw new IllegalArgumentException("이미 방장입니다");
        }
        RoomMember target = roomMemberRepository.findByRoomIdAndMemberId(roomId, newOwnerId)
                .orElseThrow(() -> new NoSuchElementException("이 방의 참여자가 아닙니다: " + newOwnerId));
        room.changeOwner(target.getMember());
        return changed(room, me.getId(), List.of(), null, me.getId());
    }

    // ---------- 나가기 / 내보내기 ----------

    /** 방 나가기. 방장이 나가면 가장 먼저 들어온 참여자가 방장, 마지막 사람이 나가면 방 삭제 */
    @Transactional
    public MembershipChange leave(Long roomId, String username) {
        Member me = findMember(username);
        ChatRoom room = requireGroupMember(roomId, me);
        roomMemberRepository.findByRoomIdAndMemberId(roomId, me.getId()).ifPresent(roomMemberRepository::delete);
        roomMemberRepository.flush();

        List<RoomMember> rest = roomMemberRepository.findByRoomIdWithMember(roomId);
        if (rest.isEmpty()) {
            deleteRoomData(roomId);
            return new MembershipChange(roomId, null, List.of(), me.getUsername(), List.of(), 0, null, true, me.getId());
        }
        if (room.isOwnedBy(me)) {
            room.changeOwner(rest.get(0).getMember());
        }
        return changed(room, null, List.of(), me.getUsername(), me.getId());
    }

    /**
     * 방장이 참여자 내보내기. 방장이 풀어 줄 때까지 (비공개 방이었다가 공개로 바뀌어도) 스스로 참여할 수 없음.
     * @throws AccessDeniedException 방장이 아님 (403)
     * @throws IllegalArgumentException 나 자신 (400) — 나가려면 나가기
     */
    @Transactional
    public MembershipChange kick(Long roomId, String username, Long memberId) {
        Member me = findMember(username);
        ChatRoom room = requireGroupMember(roomId, me);
        if (!room.isOwnedBy(me)) {
            throw new AccessDeniedException("방장만 내보낼 수 있습니다");
        }
        if (me.getId().equals(memberId)) {
            throw new IllegalArgumentException("나 자신은 내보낼 수 없습니다. 방 나가기를 이용하세요");
        }
        RoomMember target = roomMemberRepository.findByRoomIdAndMemberId(roomId, memberId)
                .orElseThrow(() -> new NoSuchElementException("이 방의 참여자가 아닙니다: " + memberId));
        String removed = target.getMember().getUsername();
        try {
            banRepository.save(new RoomBan(room, target.getMember())); // 비공개 방도: 나중에 공개로 바뀔 수 있음
            roomMemberRepository.delete(target);
            roomMemberRepository.flush();
        } catch (DataIntegrityViolationException | OptimisticLockingFailureException e) {
            // 거의 동시에 두 번 누름: 먼저 온 요청이 이미 내보냄
            throw new NoSuchElementException("이 방의 참여자가 아닙니다: " + memberId);
        }
        return changed(room, null, List.of(), removed, me.getId());
    }

    /** 내보내져 다시 참여할 수 없는 사람들 (최근 순). 방장만 */
    public List<MemberSummary> bans(Long roomId, String username) {
        requireOwner(roomId, username);
        return banRepository.findByRoomIdWithMember(roomId).stream().map(b -> MemberSummary.from(b.getMember())).toList();
    }

    /** 다시 참여할 수 있게 풀기 (방에 넣지는 않음). 방장만. 막혀 있지 않은 사람이면 그대로 */
    @Transactional
    public void unban(Long roomId, String username, Long memberId) {
        requireOwner(roomId, username);
        banRepository.deleteOne(roomId, memberId);
    }

    private void requireOwner(Long roomId, String username) {
        Member me = findMember(username);
        if (!requireGroupMember(roomId, me).isOwnedBy(me)) {
            throw new AccessDeniedException("방장만 할 수 있습니다");
        }
    }

    // ---------- 숨기기 (X 버튼) ----------

    /** 숨긴 결과: 알림은 숨긴 사람에게만 (다른 탭 정리용) */
    public record HiddenRoom(Long roomId, String username, Long actorId) {
    }

    /**
     * 목록의 X: 1:1 방·단체방 모두 **내 목록에서만** 숨김. 방·메시지·참여는 그대로이고 다른 사람에게는 변화 없음
     * (단체방은 참여자 수·읽음·온라인 표시도 그대로).
     * 다시 보이는 때: 그 방에 새 메시지가 오면 / 1:1 방은 다시 열면 / 단체방은 다시 초대받거나 공개 방에 다시 참여하면.
     * @throws NoSuchElementException 없는 방, 참여하지 않은 방 (404)
     */
    @Transactional
    public HiddenRoom hide(Long roomId, String username) {
        Member me = findMember(username);
        ChatRoom room = findRoom(roomId);
        if (room.isDirect()) {
            if (!room.isDirectParticipant(me.getId())) {
                throw notFound(roomId);
            }
            room.hideFor(me.getId());
        } else {
            RoomMember membership = roomMemberRepository.findByRoomIdAndMemberId(roomId, me.getId())
                    .orElseThrow(() -> notFound(roomId));
            membership.hide();
        }
        return new HiddenRoom(roomId, me.getUsername(), me.getId());
    }

    // ---------- 1:1 방 ----------

    /**
     * 친구와의 1:1 방 열기. 이미 있으면 그 방, 없으면 새로 만듦.
     * @throws AccessDeniedException 친구가 아님 (403)
     */
    @Transactional
    public DirectRoomResult openDirect(String username, Long friendId) {
        Member me = findMember(username);
        Member friend = memberRepository.findById(friendId)
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + friendId));
        if (me.getId().equals(friend.getId())) {
            throw new IllegalArgumentException("자기 자신과는 1:1 채팅을 할 수 없습니다");
        }

        var existing = chatRoomRepository.findByDirectKey(ChatRoom.directKey(me.getId(), friend.getId()));
        if (existing.isPresent()) {
            ChatRoom room = existing.get();
            room.unhideFor(me.getId()); // 내가 숨겼던 방이면 다시 내 목록에
            LastMessage last = lastMessageService.lastMessages(me.getId(), List.of(room.getId())).get(room.getId());
            return new DirectRoomResult(RoomResponse.from(room, me.getId(), 2, 0).withLastMessage(last)
                    .withBlocked(blockRepository.findBlockedIds(me.getId())),
                    RoomResponse.from(room, friend.getId(), 2, 0), friend.getUsername(), false, me.getId());
        }

        if (!friendService.areFriends(me.getId(), friend.getId())) {
            throw new AccessDeniedException("친구와만 1:1 채팅을 시작할 수 있습니다");
        }
        ChatRoom room = chatRoomRepository.save(ChatRoom.createDirect(me, friend));
        return new DirectRoomResult(RoomResponse.from(room, me.getId(), 2, 0),
                RoomResponse.from(room, friend.getId(), 2, 0), friend.getUsername(), true, me.getId());
    }

    // ---------- 삭제 ----------

    /**
     * 방 삭제 버튼(X).
     * - 단체방: 방장(또는 공개 방이면 관리자)만. 방과 메시지·첨부·읽음·참여 기록을 모두 삭제
     * - 1:1 방: **누른 사람 목록에서만 숨김**. 방·메시지는 그대로이고 상대 목록에는 계속 보임.
     *   새 메시지가 오거나(누가 보내든) 친구 목록에서 다시 열면 다시 보임
     * @throws NoSuchElementException 없는 방, 또는 내가 볼 수 없는 방 (404)
     * @throws AccessDeniedException  방장이 아님 (403)
     */
    @Transactional
    public DeletedRoom delete(Long roomId, String username) {
        ChatRoom room = findRoom(roomId);
        Member member = findMember(username);

        List<String> participants;
        if (room.isDirect()) {
            if (!room.isDirectParticipant(member.getId())) {
                throw notFound(roomId);
            }
            room.hideFor(member.getId());
            return new DeletedRoom(roomId, true, List.of(member.getUsername()), true, member.getId()); // 알림은 나에게만 (다른 탭)
        } else {
            boolean joined = roomMemberRepository.existsByRoomIdAndMemberId(roomId, member.getId());
            boolean moderator = member.isAdmin() && room.isPublicGroup();
            if (!joined && !moderator) {
                if (room.isPublicGroup()) {
                    throw new AccessDeniedException("방장만 삭제할 수 있습니다");
                }
                throw notFound(roomId);
            }
            if (!room.isOwnedBy(member) && !moderator) {
                throw new AccessDeniedException("방장만 삭제할 수 있습니다");
            }
            participants = roomMemberRepository.findUsernamesByRoomId(roomId);
        }

        deleteRoomData(roomId);
        return new DeletedRoom(roomId, false, participants, false, member.getId());
    }

    // ---------- 회원 탈퇴 ----------

    /**
     * 탈퇴할 회원을 참여한 단체방에서 모두 내보냄 (나가기와 같은 규칙: 방장 넘어감, 마지막이면 방 삭제).
     * 상대도 이미 탈퇴한 1:1 방은 볼 사람이 없으므로 삭제.
     */
    @Transactional
    public List<MembershipChange> leaveAll(String username) {
        Long myId = findMember(username).getId();
        List<Long> groups = new ArrayList<>();
        List<Long> abandoned = new ArrayList<>();
        for (ChatRoom room : chatRoomRepository.findAllParticipating(myId)) {
            if (!room.isDirect()) {
                groups.add(room.getId());
            } else if (room.partnerOf(myId).isWithdrawn()) {
                abandoned.add(room.getId());
            }
        }
        List<MembershipChange> changes = new ArrayList<>();
        for (Long roomId : groups) {
            changes.add(leave(roomId, username));
            chatRoomRepository.flush(); // 다음 방 삭제가 영속성 컨텍스트를 비워도 바뀐 방장이 사라지지 않게 먼저 저장
        }
        abandoned.forEach(this::deleteRoomData);
        return changes;
    }

    /** 1:1 방 상대에게 보낼 바뀐 방 정보: 상대 아이디 → 방 */
    public Map<String, RoomResponse> directRoomsOf(Member member) {
        Map<String, RoomResponse> result = new LinkedHashMap<>();
        for (ChatRoom room : chatRoomRepository.findAllParticipating(member.getId())) {
            if (room.isDirect()) {
                Member partner = room.partnerOf(member.getId());
                result.put(partner.getUsername(), RoomResponse.from(room, partner.getId(), 2, 0));
            }
        }
        return result;
    }

    // ---------- 내부 ----------

    /** 방과 딸린 기록 모두 삭제 (외래키 순서: 숨김 → 멘션 → 메시지 → 읽음 → 참여자 → 내보낸 기록 → 방) */
    private void deleteRoomData(Long roomId) {
        attachmentStorage.deleteAfterCommit(chatMessageRepository.findAttachmentNamesByRoomId(roomId));
        hiddenMessageRepository.deleteAllByRoomId(roomId);
        chatMessageRepository.deleteMentionsByRoomId(roomId);
        chatMessageRepository.deleteAllByRoomId(roomId);
        readStatusRepository.deleteAllByRoomId(roomId);
        roomMemberRepository.deleteAllByRoomId(roomId);
        banRepository.deleteAllByRoomId(roomId);
        chatRoomRepository.deleteById(roomId);
    }

    /** inviter의 친구들을 참여자로 추가 (이미 참여한 사람·나 자신은 건너뜀). 새로 추가된 회원 반환 */
    private List<Member> addFriends(ChatRoom room, Member inviter, List<Long> friendIds) {
        if (friendIds == null || friendIds.isEmpty()) {
            return List.of();
        }
        List<Member> added = new ArrayList<>();
        for (Long id : new LinkedHashSet<>(friendIds)) {
            if (id == null || id.equals(inviter.getId())) {
                continue;
            }
            Member friend = memberRepository.findById(id)
                    .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + id));
            if (!friendService.areFriends(inviter.getId(), friend.getId())) {
                throw new AccessDeniedException("친구만 초대할 수 있습니다: " + friend.getNickname());
            }
            var existing = roomMemberRepository.findByRoomIdAndMemberId(room.getId(), friend.getId());
            if (existing.isEmpty()) {
                liftBan(room, inviter, friend);
                roomMemberRepository.save(new RoomMember(room, friend, historyStartFor(room, friend)));
                added.add(friend);
            } else if (existing.get().unhide()) {
                added.add(friend); // 이미 참여 중이지만 방을 숨겨 둔 친구 → 다시 초대받으면 목록에 다시 보이게
            }
        }
        return added;
    }

    /**
     * 새 참여자에게 보이지 않을 마지막 메시지 id = 지금까지의 대화 전부.
     * 공개 방에 들어오는 관리자는 참여 전에도 볼 수 있던 만큼 그대로 보임
     */
    private long historyStartFor(ChatRoom room, Member member) {
        return room.isPublicGroup() && member.isAdmin()
                ? room.getPublicSinceMessageId()
                : chatMessageRepository.findLastId(room.getId());
    }

    /** 내보내진 사람은 방장이 초대할 때만 다시 들어올 수 있음 (비공개 방에서 내보낸 사람은 비공개인 동안 누구나). 초대하면 풀림 */
    private void liftBan(ChatRoom room, Member inviter, Member friend) {
        var ban = banRepository.findByRoomIdAndMemberId(room.getId(), friend.getId());
        if (ban.isEmpty()) {
            return;
        }
        if (!room.isOwnedBy(inviter) && !ban.get().anyMemberCanInvite()) {
            throw new AccessDeniedException("내보낸 사람은 방장만 다시 초대할 수 있습니다: " + friend.getNickname());
        }
        banRepository.deleteOne(room.getId(), friend.getId());
    }

    /** 단체방이고 내가 참여자여야 함 (비공개 방이면 404, 참여 안 한 공개 방이면 403) */
    private ChatRoom requireGroupMember(Long roomId, Member me) {
        ChatRoom room = findRoom(roomId);
        if (room.isDirect()) {
            throw new IllegalArgumentException("1:1 방에서는 할 수 없습니다");
        }
        if (!roomMemberRepository.existsByRoomIdAndMemberId(roomId, me.getId())) {
            if (room.isPublicGroup()) {
                throw new AccessDeniedException("채팅방에 참여한 뒤 이용할 수 있습니다");
            }
            throw notFound(roomId);
        }
        return room;
    }

    private MembershipChange changed(ChatRoom room, Long viewerId, List<String> added, String removed, Long actorId) {
        long count = roomMemberRepository.countByRoomId(room.getId());
        return new MembershipChange(room.getId(), RoomResponse.from(room, viewerId, count, 0), added, removed,
                roomMemberRepository.findUsernamesByRoomId(room.getId()), count, room.getOwner().getId(), false, actorId);
    }

    private Map<Long, Long> memberCounts(List<ChatRoom> rooms) {
        List<Long> ids = rooms.stream().filter(r -> !r.isDirect()).map(ChatRoom::getId).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        Map<Long, Long> result = new HashMap<>();
        for (Object[] row : roomMemberRepository.countByRoomIds(ids)) {
            result.put((Long) row[0], (Long) row[1]);
        }
        return result;
    }

    private ChatRoom findRoom(Long roomId) {
        return chatRoomRepository.findById(roomId).orElseThrow(() -> notFound(roomId));
    }

    private Member findMember(String username) {
        return memberRepository.findByUsername(username)
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + username));
    }

    private static NoSuchElementException notFound(Long roomId) {
        return new NoSuchElementException("채팅방을 찾을 수 없습니다: " + roomId);
    }
}
