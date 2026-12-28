package io.github.jihu1130.flowchat.domain.member.service;

import io.github.jihu1130.flowchat.domain.block.repository.MemberBlockRepository;
import io.github.jihu1130.flowchat.domain.friend.dto.FriendDtos.FriendEvent;
import io.github.jihu1130.flowchat.domain.friend.entity.Friendship;
import io.github.jihu1130.flowchat.domain.friend.repository.FriendshipRepository;
import io.github.jihu1130.flowchat.domain.friend.service.FriendService.Notice;
import io.github.jihu1130.flowchat.domain.member.dto.MemberSummary;
import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.message.repository.HiddenMessageRepository;
import io.github.jihu1130.flowchat.domain.room.dto.RoomResponse;
import io.github.jihu1130.flowchat.domain.room.repository.RoomBanRepository;
import io.github.jihu1130.flowchat.domain.room.service.ChatRoomService;
import io.github.jihu1130.flowchat.domain.room.service.ChatRoomService.MembershipChange;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

/**
 * 회원 탈퇴 (되돌릴 수 없음).
 * - 지움: 아이디·닉네임·소개·사진·비밀번호, 친구·요청·차단, "나에게서 삭제" 기록
 * - 단체방에서는 모두 나감. 1:1 방은 상대에게 그대로 남고 상대 이름이 "탈퇴한 회원"이 됨
 * - 보낸 메시지는 남은 사람들의 대화라 지우지 않음 (보낸 사람은 "탈퇴한 회원")
 */
@Service
@RequiredArgsConstructor
public class WithdrawalService {

    /** 알릴 내용. partnerRooms: 1:1 상대 아이디 → 바뀐 방 */
    public record Withdrawal(Long memberId, List<MembershipChange> leftRooms, List<Notice> friendNotices,
                             Map<String, RoomResponse> partnerRooms) {
    }

    private final MemberRepository memberRepository;
    private final FriendshipRepository friendshipRepository;
    private final MemberBlockRepository blockRepository;
    private final HiddenMessageRepository hiddenMessageRepository;
    private final RoomBanRepository banRepository;
    private final ChatRoomService chatRoomService;
    private final PasswordEncoder passwordEncoder;
    private final ProfileImageStorage imageStorage;

    /** @throws IllegalArgumentException 비밀번호가 틀림, 관리자 계정 (400) */
    @Transactional
    public Withdrawal withdraw(String username, String password) {
        Member me = find(username);
        if (!passwordEncoder.matches(password, me.getPassword())) {
            throw new IllegalArgumentException("비밀번호가 일치하지 않습니다");
        }
        if (me.isAdmin()) {
            throw new IllegalArgumentException("관리자는 탈퇴할 수 없습니다. 다른 관리자가 권한을 먼저 바꿔야 합니다");
        }

        List<Notice> notices = new ArrayList<>();
        for (Friendship f : friendshipRepository.findAllInvolving(me.getId())) {
            String type = f.isAccepted() ? "FRIEND_REMOVED"
                    : f.getRequester().getId().equals(me.getId()) ? "REQUEST_CANCELED" : "REQUEST_REJECTED";
            notices.add(new Notice(f.other(me.getId()).getUsername(), new FriendEvent(type, MemberSummary.from(me))));
            friendshipRepository.delete(f);
        }
        blockRepository.deleteAll(blockRepository.findAllInvolving(me.getId()));
        hiddenMessageRepository.deleteAllByMemberId(me.getId());
        banRepository.deleteAllByMemberId(me.getId());
        List<MembershipChange> left = chatRoomService.leaveAll(username);

        Member member = find(username); // 위의 일괄 삭제가 영속성 컨텍스트를 비우므로 다시 조회
        String image = member.getProfileImage();
        member.withdraw(passwordEncoder.encode(UUID.randomUUID().toString()));
        memberRepository.flush();
        deleteImageAfterCommit(image);
        return new Withdrawal(member.getId(), left, notices, chatRoomService.directRoomsOf(member));
    }

    private void deleteImageAfterCommit(String image) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                imageStorage.delete(image);
            }
        });
    }

    private Member find(String username) {
        return memberRepository.findByUsername(username)
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + username));
    }
}
