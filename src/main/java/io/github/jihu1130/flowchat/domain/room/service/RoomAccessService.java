package io.github.jihu1130.flowchat.domain.room.service;

import io.github.jihu1130.flowchat.domain.block.repository.MemberBlockRepository;
import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import io.github.jihu1130.flowchat.domain.room.entity.RoomMember;
import io.github.jihu1130.flowchat.domain.room.repository.ChatRoomRepository;
import io.github.jihu1130.flowchat.domain.room.repository.RoomMemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * 방 접근 권한 검사 한 곳에 모음.
 * 메시지 조회/전송, 첨부, 접속자, 읽음 처리, WebSocket 구독이 모두 이걸 거침.
 *
 * - 1:1 방: 두 참여자만
 * - 단체방: 참여자(RoomMember)만
 *   - 비공개 방에 참여하지 않았으면 "없는 방"과 같은 404 → 방이 있는지조차 알 수 없게
 *   - 공개 방에 참여하지 않았으면 403 (둘러보기에서 보이는 방이므로 "참여 후 이용" 안내)
 *   - 관리자는 공개 방을 참여하지 않고도 볼 수 있음 (신고된 메시지 삭제 등 관리용). 비공개였을 때의 대화는 제외
 *   - 참여 전 대화는 보이지 않음 (historyStart)
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RoomAccessService {

    /** 접근 확인된 방 요약 (트랜잭션 밖에서도 안전하게 쓰도록 필요한 값만 담음). participantUsernames = 알림 받을 사람들 */
    public record RoomInfo(Long roomId, boolean direct, List<String> participantUsernames) {
    }

    private final ChatRoomRepository chatRoomRepository;
    private final MemberRepository memberRepository;
    private final RoomMemberRepository roomMemberRepository;
    private final MemberBlockRepository blockRepository;

    /** 접근 가능한 방이면 요약, 아니면 NoSuchElementException(404) 또는 AccessDeniedException(403, 참여 안 한 공개 방) */
    public RoomInfo requireAccess(Long roomId, String username) {
        ChatRoom room = chatRoomRepository.findById(roomId).orElseThrow(() -> notFound(roomId));
        Member member = username == null ? null : memberRepository.findByUsername(username).orElse(null);

        if (room.isDirect()) {
            if (member == null || !room.isDirectParticipant(member.getId())) {
                throw notFound(roomId);
            }
            return new RoomInfo(room.getId(), true,
                    List.of(room.getMemberA().getUsername(), room.getMemberB().getUsername()));
        }

        boolean joined = member != null && roomMemberRepository.existsByRoomIdAndMemberId(roomId, member.getId());
        // skip-login 개발 모드(로그인 정보 없음)와 관리자는 공개 방을 참여 없이 볼 수 있음
        boolean publicViewer = room.isPublicGroup() && (member == null || member.isAdmin());
        if (!joined && !publicViewer) {
            if (room.isPublicGroup()) {
                throw new AccessDeniedException("채팅방에 참여한 뒤 이용할 수 있습니다");
            }
            throw notFound(roomId);
        }
        return new RoomInfo(room.getId(), false, roomMemberRepository.findUsernamesByRoomId(roomId));
    }

    /**
     * 메시지 보내기·파일 올리기·입력 중 알림처럼 "참여해서 하는 일"용: 관리자 열람 권한으로는 안 되고 실제 참여자여야 함.
     * 1:1 방은 차단·탈퇴한 상대가 아니어야 함
     */
    public RoomInfo requireMember(Long roomId, String username) {
        RoomInfo info = requireAccess(roomId, username);
        if (!info.direct() && (username == null || !info.participantUsernames().contains(username))) {
            throw new AccessDeniedException("채팅방에 참여한 뒤 이용할 수 있습니다");
        }
        requireNotBlocked(roomId, username);
        return info;
    }

    /**
     * 1:1 방에서 새 내용을 보낼 수 있는지 (메시지 수정도 새 내용이므로 포함). 단체방은 항상 통과.
     * @throws SendBlockedException 내가 차단한 상대, 나를 차단한 상대, 탈퇴한 상대 (403)
     */
    public void requireNotBlocked(Long roomId, String username) {
        ChatRoom room = chatRoomRepository.findById(roomId).orElseThrow(() -> notFound(roomId));
        if (!room.isDirect()) {
            return;
        }
        Member me = memberRepository.findByUsername(username).orElseThrow(() -> notFound(roomId));
        Member partner = room.partnerOf(me.getId());
        if (partner.isWithdrawn()) {
            throw new SendBlockedException(roomId, "탈퇴한 회원에게는 메시지를 보낼 수 없습니다");
        }
        if (blockRepository.existsByBlockerIdAndBlockedId(me.getId(), partner.getId())) {
            throw new SendBlockedException(roomId, "차단한 상대입니다. 차단을 해제하면 보낼 수 있습니다");
        }
        if (blockRepository.existsByBlockerIdAndBlockedId(partner.getId(), me.getId())) {
            throw new SendBlockedException(roomId, "이 상대에게는 메시지를 보낼 수 없습니다");
        }
    }

    /**
     * 이 사람에게 보이지 않는 마지막 메시지 id (이보다 큰 id만 보임, 0이면 모두 보임).
     * 참여자: 참여할 때 정해진 값. 참여하지 않은 관리자: 방이 비공개였을 때의 대화까지. 1:1 방: 0
     */
    public long historyStart(ChatRoom room, Long viewerId) {
        if (room.isDirect()) {
            return 0;
        }
        return (viewerId == null ? Optional.<RoomMember>empty()
                : roomMemberRepository.findByRoomIdAndMemberId(room.getId(), viewerId))
                .map(RoomMember::getHistoryStartId)
                .orElse(room.getPublicSinceMessageId());
    }

    /** 이 메시지를 볼 수 있는 아이디인지 판단하는 조건. 방에 들어올 수 있는 모두가 볼 수 있으면 empty */
    public Optional<Predicate<String>> messageAudience(Long roomId, Long messageId) {
        ChatRoom room = chatRoomRepository.findById(roomId).orElseThrow(() -> notFound(roomId));
        if (room.isDirect()) {
            return Optional.empty();
        }
        Set<String> cannotSee = roomMemberRepository.findHistoryStarts(roomId).stream()
                .filter(row -> (Long) row[1] >= messageId)
                .map(row -> (String) row[0])
                .collect(Collectors.toSet());
        boolean outsiders = messageId > room.getPublicSinceMessageId();
        if (cannotSee.isEmpty() && outsiders) {
            return Optional.empty();
        }
        Set<String> members = Set.copyOf(roomMemberRepository.findUsernamesByRoomId(roomId));
        return Optional.of(u -> !cannotSee.contains(u) && (outsiders || members.contains(u)));
    }

    public boolean canAccess(Long roomId, String username) {
        try {
            requireAccess(roomId, username);
            return true;
        } catch (NoSuchElementException | AccessDeniedException e) {
            return false;
        }
    }

    /** 이 방의 참여자인지 (관리자 열람 권한과 무관하게 실제로 참여했는지) */
    public boolean isMember(ChatRoom room, Long memberId) {
        return room.isDirect() ? room.isDirectParticipant(memberId)
                : roomMemberRepository.existsByRoomIdAndMemberId(room.getId(), memberId);
    }

    private static NoSuchElementException notFound(Long roomId) {
        return new NoSuchElementException("채팅방을 찾을 수 없습니다: " + roomId);
    }
}
