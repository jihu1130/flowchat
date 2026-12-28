package io.github.jihu1130.flowchat.domain.block.service;

import io.github.jihu1130.flowchat.domain.block.entity.MemberBlock;
import io.github.jihu1130.flowchat.domain.block.repository.MemberBlockRepository;
import io.github.jihu1130.flowchat.domain.friend.dto.FriendDtos.FriendEvent;
import io.github.jihu1130.flowchat.domain.friend.repository.FriendshipRepository;
import io.github.jihu1130.flowchat.domain.friend.service.FriendService.Notice;
import io.github.jihu1130.flowchat.domain.member.dto.MemberSummary;
import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

/**
 * 사용자 차단.
 * - 친구 관계와 대기 중인 친구 요청이 없어지고, 차단하는 동안 서로 다시 요청할 수 없음
 * - 1:1 방에서는 둘 다 메시지를 보낼 수 없음 (RoomAccessService.requireNotBlocked). 지난 대화는 그대로
 * - 단체방은 그대로 (같은 방에 있으면 서로의 메시지가 보임)
 * - 상대에게 차단됐다고 알리지 않음 (친구였다면 "친구가 끊김"으로만 보임)
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BlockService {

    private final MemberBlockRepository blockRepository;
    private final FriendshipRepository friendshipRepository;
    private final MemberRepository memberRepository;

    /** 내가 차단한 사람들 (최근 순) */
    public List<MemberSummary> blocked(String myUsername) {
        return blockRepository.findMine(find(myUsername).getId()).stream()
                .map(b -> MemberSummary.from(b.getBlocked()))
                .toList();
    }

    /** 차단. 이미 차단했으면 아무 일도 안 함. 반환: 보낼 알림들 (상대: 친구 관계가 사라짐, 나: 다른 탭용) */
    @Transactional
    public List<Notice> block(String myUsername, Long targetId) {
        Member me = find(myUsername);
        if (me.getId().equals(targetId)) {
            throw new IllegalArgumentException("자기 자신은 차단할 수 없습니다");
        }
        Member target = memberRepository.findById(targetId)
                .filter(m -> !m.isWithdrawn())
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + targetId));
        if (blockRepository.existsByBlockerIdAndBlockedId(me.getId(), targetId)) {
            return List.of();
        }
        try {
            blockRepository.saveAndFlush(new MemberBlock(me, target));
        } catch (DataIntegrityViolationException e) {
            throw new IllegalArgumentException("이미 차단한 회원입니다"); // 동시에 두 번 누름
        }

        List<Notice> notices = new ArrayList<>();
        friendshipRepository.findBetween(me.getId(), targetId).ifPresent(f -> {
            String type = f.isAccepted() ? "FRIEND_REMOVED"
                    : f.getRequester().getId().equals(me.getId()) ? "REQUEST_CANCELED" : "REQUEST_REJECTED";
            friendshipRepository.delete(f);
            notices.add(new Notice(target.getUsername(), new FriendEvent(type, MemberSummary.from(me))));
        });
        notices.add(new Notice(me.getUsername(), new FriendEvent("BLOCKED", MemberSummary.from(target))));
        return notices;
    }

    /** 차단 해제. 친구 관계는 돌아오지 않음 (다시 요청해야 함). 차단하지 않은 사람이면 아무 일도 안 함 */
    @Transactional
    public List<Notice> unblock(String myUsername, Long targetId) {
        Member me = find(myUsername);
        return blockRepository.findByBlockerIdAndBlockedId(me.getId(), targetId)
                .map(b -> {
                    blockRepository.delete(b);
                    return List.of(new Notice(me.getUsername(), new FriendEvent("UNBLOCKED", MemberSummary.from(b.getBlocked()))));
                })
                .orElse(List.of());
    }

    private Member find(String username) {
        return memberRepository.findByUsername(username)
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + username));
    }
}
