package io.github.jihu1130.flowchat.domain.friend.service;

import io.github.jihu1130.flowchat.domain.block.repository.MemberBlockRepository;
import io.github.jihu1130.flowchat.domain.friend.dto.FriendDtos.*;
import io.github.jihu1130.flowchat.domain.friend.entity.Friendship;
import io.github.jihu1130.flowchat.domain.friend.repository.FriendshipRepository;
import io.github.jihu1130.flowchat.domain.member.dto.MemberSummary;
import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.member.service.MemberRanker;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Set;

/**
 * 친구 요청 → 수락 방식.
 * 각 동작은 "누구에게 어떤 알림을 보낼지"(Notice)를 함께 돌려주고, 실제 전송은 컨트롤러가 함
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FriendService {

    /** 알림 대상(username)과 내용 */
    public record Notice(String toUsername, FriendEvent event) {
    }

    private final FriendshipRepository friendshipRepository;
    private final MemberRepository memberRepository;
    private final MemberBlockRepository blockRepository;

    /** 친구 검색 결과 최대 개수 */
    public static final int SEARCH_LIMIT = 20;

    /**
     * 아이디로 회원 찾기: 아이디가 비슷한 순 (MemberRanker, 최대 20명).
     * abcd 는 abc(앞부분)로도, abd(한 글자 빠짐)로도 찾을 수 있음 — 더 비슷한 아이디가 먼저.
     * 정지됐거나 탈퇴한 회원, 나를 차단한 회원은 나오지 않음. 내가 차단한 회원은 BLOCKED로 나옴 (해제할 수 있게).
     */
    public List<MemberSearchResponse> search(String myUsername, String query) {
        Member me = find(myUsername);
        Set<Long> blockedMe = blockRepository.findBlockerIds(me.getId());
        Set<Long> blockedByMe = blockRepository.findBlockedIds(me.getId());
        List<Member> active = memberRepository.findAll().stream()
                .filter(m -> !m.isSuspended() && !m.isWithdrawn() && !blockedMe.contains(m.getId()))
                .toList();
        return MemberRanker.rank(active, query, false).stream()
                .limit(SEARCH_LIMIT)
                .map(target -> blockedByMe.contains(target.getId())
                        ? new MemberSearchResponse(MemberSummary.from(target), Relation.BLOCKED, null)
                        : toSearchResponse(me, target))
                .toList();
    }

    private MemberSearchResponse toSearchResponse(Member me, Member target) {
        if (target.getId().equals(me.getId())) {
            return new MemberSearchResponse(MemberSummary.from(target), Relation.ME, null);
        }
        Optional<Friendship> f = friendshipRepository.findBetween(me.getId(), target.getId());
        Relation relation = f.map(x -> x.isAccepted() ? Relation.FRIEND
                        : x.getRequester().getId().equals(me.getId()) ? Relation.SENT : Relation.RECEIVED)
                .orElse(Relation.NONE);
        Long requestId = f.filter(Friendship::isPending).map(Friendship::getId).orElse(null);
        return new MemberSearchResponse(MemberSummary.from(target), relation, requestId);
    }

    /** 내 친구 목록 (닉네임 순) */
    public List<MemberSummary> friends(String myUsername) {
        Member me = find(myUsername);
        return friendshipRepository.findAccepted(me.getId()).stream()
                .map(f -> MemberSummary.from(f.other(me.getId())))
                .sorted(Comparator.comparing(MemberSummary::nickname))
                .toList();
    }

    /** 받은/보낸 대기 중 요청 */
    public FriendRequestsResponse requests(String myUsername) {
        Member me = find(myUsername);
        List<FriendRequestResponse> received = friendshipRepository.findReceivedPending(me.getId()).stream()
                .map(f -> new FriendRequestResponse(f.getId(), MemberSummary.from(f.getRequester()), f.getCreatedAt()))
                .toList();
        List<FriendRequestResponse> sent = friendshipRepository.findSentPending(me.getId()).stream()
                .map(f -> new FriendRequestResponse(f.getId(), MemberSummary.from(f.getAddressee()), f.getCreatedAt()))
                .toList();
        return new FriendRequestsResponse(received, sent);
    }

    public boolean areFriends(Long a, Long b) {
        return friendshipRepository.findBetween(a, b).map(Friendship::isAccepted).orElse(false);
    }

    /**
     * 친구 요청 보내기.
     * 상대가 이미 나에게 요청해 둔 상태면 바로 수락 처리 (서로 요청한 것 = 친구)
     */
    @Transactional
    public Notice sendRequest(String myUsername, String targetUsername) {
        Member me = find(myUsername);
        Member target = memberRepository.findByUsername(targetUsername.trim())
                .orElseThrow(() -> new NoSuchElementException("해당 아이디의 회원이 없습니다"));
        if (target.getId().equals(me.getId())) {
            throw new IllegalArgumentException("자기 자신에게는 친구 요청을 보낼 수 없습니다");
        }
        if (blockRepository.existsByBlockerIdAndBlockedId(me.getId(), target.getId())) {
            throw new IllegalArgumentException("차단한 회원입니다. 먼저 차단을 해제하세요");
        }
        if (blockRepository.existsByBlockerIdAndBlockedId(target.getId(), me.getId())) {
            throw new NoSuchElementException("해당 아이디의 회원이 없습니다"); // 차단됐다는 사실을 알리지 않음 (검색에도 안 나옴)
        }

        Optional<Friendship> existing = friendshipRepository.findBetween(me.getId(), target.getId());
        if (existing.isPresent()) {
            Friendship f = existing.get();
            if (f.isAccepted()) {
                throw new IllegalArgumentException("이미 친구입니다");
            }
            if (f.getRequester().getId().equals(me.getId())) {
                throw new IllegalArgumentException("이미 친구 요청을 보냈습니다");
            }
            f.accept(); // 상대가 보낸 요청이 있었음 → 수락
            return new Notice(target.getUsername(), new FriendEvent("REQUEST_ACCEPTED", MemberSummary.from(me)));
        }

        friendshipRepository.save(Friendship.request(me, target));
        return new Notice(target.getUsername(), new FriendEvent("REQUEST_RECEIVED", MemberSummary.from(me)));
    }

    /** 받은 요청 수락 (받은 사람만) */
    @Transactional
    public Notice accept(String myUsername, Long requestId) {
        Member me = find(myUsername);
        Friendship f = findPending(requestId);
        if (!f.getAddressee().getId().equals(me.getId())) {
            throw new AccessDeniedException("내가 받은 요청만 수락할 수 있습니다");
        }
        f.accept();
        return new Notice(f.getRequester().getUsername(), new FriendEvent("REQUEST_ACCEPTED", MemberSummary.from(me)));
    }

    /** 받은 요청 거절 또는 보낸 요청 취소 (요청 당사자 둘만) */
    @Transactional
    public Notice decline(String myUsername, Long requestId) {
        Member me = find(myUsername);
        Friendship f = findPending(requestId);
        boolean iReceived = f.getAddressee().getId().equals(me.getId());
        boolean iSent = f.getRequester().getId().equals(me.getId());
        if (!iReceived && !iSent) {
            throw new AccessDeniedException("내 친구 요청이 아닙니다");
        }
        friendshipRepository.delete(f);
        Member other = f.other(me.getId());
        return new Notice(other.getUsername(),
                new FriendEvent(iReceived ? "REQUEST_REJECTED" : "REQUEST_CANCELED", MemberSummary.from(me)));
    }

    /** 친구 끊기 */
    @Transactional
    public Notice remove(String myUsername, Long friendId) {
        Member me = find(myUsername);
        Friendship f = friendshipRepository.findBetween(me.getId(), friendId)
                .filter(Friendship::isAccepted)
                .orElseThrow(() -> new NoSuchElementException("친구가 아닙니다"));
        friendshipRepository.delete(f);
        return new Notice(f.other(me.getId()).getUsername(), new FriendEvent("FRIEND_REMOVED", MemberSummary.from(me)));
    }

    private Friendship findPending(Long requestId) {
        return friendshipRepository.findById(requestId)
                .filter(Friendship::isPending)
                .orElseThrow(() -> new NoSuchElementException("친구 요청을 찾을 수 없습니다"));
    }

    private Member find(String username) {
        return memberRepository.findByUsername(username)
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + username));
    }
}
