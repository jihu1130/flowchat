package io.github.jihu1130.flowchat.domain.room.service;

import io.github.jihu1130.flowchat.domain.friend.service.FriendService;
import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.message.repository.ChatMessageRepository;
import io.github.jihu1130.flowchat.domain.message.repository.HiddenMessageRepository;
import io.github.jihu1130.flowchat.domain.message.service.AttachmentStorage;
import io.github.jihu1130.flowchat.domain.read.repository.RoomReadStatusRepository;
import io.github.jihu1130.flowchat.domain.read.service.ReadStatusService;
import io.github.jihu1130.flowchat.domain.room.dto.RoomCreateRequest;
import io.github.jihu1130.flowchat.domain.room.dto.RoomResponse;
import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import io.github.jihu1130.flowchat.domain.room.repository.ChatRoomRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatRoomService {

    /** 1:1 방 열기 결과: 나/상대 각각 기준의 응답 + 새로 만들었는지 */
    public record DirectRoomResult(RoomResponse forMe, RoomResponse forPartner, String partnerUsername, boolean created) {
    }

    /** 삭제된 방 정보 (알림 대상 결정용). 1:1 방이면 두 참여자 아이디 */
    public record DeletedRoom(Long roomId, boolean direct, List<String> participantUsernames) {
    }

    private final ChatRoomRepository chatRoomRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final AttachmentStorage attachmentStorage;
    private final HiddenMessageRepository hiddenMessageRepository;
    private final MemberRepository memberRepository;
    private final RoomReadStatusRepository readStatusRepository;
    private final ReadStatusService readStatusService;
    private final FriendService friendService;

    /** 로그인 정보가 없을 때: 공개 방만 */
    public List<RoomResponse> findAll() {
        return chatRoomRepository.findByTypeOrderByCreatedAtDesc(ChatRoom.Type.GROUP).stream()
                .map(RoomResponse::from)
                .toList();
    }

    /** 이 회원에게 보이는 방(공개 방 + 내 1:1 방) + 방별 안 읽은 메시지 수 */
    public List<RoomResponse> findAll(String username) {
        Member me = findMember(username);
        Map<Long, Long> unread = readStatusService.unreadCounts(username);
        return chatRoomRepository.findVisible(me.getId()).stream()
                .map(room -> RoomResponse.from(room, me.getId(), unread.getOrDefault(room.getId(), 0L)))
                .toList();
    }

    /** 공개 채팅방 만들기 */
    @Transactional
    public RoomResponse create(RoomCreateRequest request, String username) {
        Member owner = findMember(username);
        ChatRoom room = ChatRoom.create(request.name().trim(), owner);
        return RoomResponse.from(chatRoomRepository.save(room));
    }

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
            return new DirectRoomResult(RoomResponse.from(room, me.getId(), 0),
                    RoomResponse.from(room, friend.getId(), 0), friend.getUsername(), false);
        }

        if (!friendService.areFriends(me.getId(), friend.getId())) {
            throw new AccessDeniedException("친구와만 1:1 채팅을 시작할 수 있습니다");
        }
        ChatRoom room = chatRoomRepository.save(ChatRoom.createDirect(me, friend));
        return new DirectRoomResult(RoomResponse.from(room, me.getId(), 0),
                RoomResponse.from(room, friend.getId(), 0), friend.getUsername(), true);
    }

    /**
     * 방 삭제: 공개 방은 만든 사람 또는 관리자, 1:1 방은 두 참여자 (관리자도 남의 1:1 방은 못 봄). 메시지/읽음 기록도 함께 삭제.
     * @throws NoSuchElementException 없는 방, 또는 내가 볼 수 없는 1:1 방 (404)
     * @throws AccessDeniedException  공개 방의 방장이 아님 (403)
     */
    @Transactional
    public DeletedRoom delete(Long roomId, String username) {
        ChatRoom room = chatRoomRepository.findById(roomId)
                .orElseThrow(() -> new NoSuchElementException("채팅방을 찾을 수 없습니다: " + roomId));
        Member member = findMember(username);

        if (!room.isAccessibleBy(member.getId())) {
            throw new NoSuchElementException("채팅방을 찾을 수 없습니다: " + roomId);
        }
        if (!room.isDeletableBy(member.getId()) && !(member.isAdmin() && !room.isDirect())) {
            throw new AccessDeniedException("방을 만든 사람만 삭제할 수 있습니다");
        }

        DeletedRoom deleted = new DeletedRoom(roomId, room.isDirect(), room.isDirect()
                ? List.of(room.getMemberA().getUsername(), room.getMemberB().getUsername())
                : List.of());

        // 메시지/읽음 기록이 방을 참조(외래키)하므로 먼저 지워야 함
        attachmentStorage.deleteAfterCommit(chatMessageRepository.findAttachmentNamesByRoomId(roomId));
        hiddenMessageRepository.deleteAllByRoomId(roomId); // 메시지를 참조하므로 메시지보다 먼저
        chatMessageRepository.deleteAllByRoomId(roomId);
        readStatusRepository.deleteAllByRoomId(roomId);
        chatRoomRepository.deleteById(roomId);
        return deleted;
    }

    private Member findMember(String username) {
        return memberRepository.findByUsername(username)
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + username));
    }
}
