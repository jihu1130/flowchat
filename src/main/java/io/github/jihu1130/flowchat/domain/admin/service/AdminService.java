package io.github.jihu1130.flowchat.domain.admin.service;

import io.github.jihu1130.flowchat.domain.admin.dto.AdminMemberPage;
import io.github.jihu1130.flowchat.domain.admin.dto.AdminMemberResponse;
import io.github.jihu1130.flowchat.domain.admin.dto.AdminStatsResponse;
import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.entity.Role;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.member.service.MemberRanker;
import io.github.jihu1130.flowchat.domain.message.repository.ChatMessageRepository;
import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import io.github.jihu1130.flowchat.domain.room.repository.ChatRoomRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.NoSuchElementException;

/**
 * 관리자 기능: 통계, 회원 목록, 권한 변경, 계정 정지.
 * URL(/api/admin/**)로도 막지만, 서비스에서도 요청한 사람이 ADMIN인지 한 번 더 확인 (skip-login 모드 등 대비).
 * 자기 자신의 권한 변경/정지는 막음 → 관리자가 실수로 스스로를 잠그는 일 방지.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminService {

    private final MemberRepository memberRepository;
    private final ChatRoomRepository chatRoomRepository;
    private final ChatMessageRepository chatMessageRepository;

    public AdminStatsResponse stats(String adminUsername) {
        requireAdmin(adminUsername);
        return new AdminStatsResponse(
                memberRepository.countByWithdrawnAtIsNull(),
                memberRepository.countByRole(Role.ADMIN),
                memberRepository.countBySuspendedTrue(),
                chatRoomRepository.countByTypeAndVisibility(ChatRoom.Type.GROUP, ChatRoom.Visibility.PUBLIC),
                chatRoomRepository.countByTypeAndVisibility(ChatRoom.Type.GROUP, ChatRoom.Visibility.PRIVATE),
                chatRoomRepository.countByType(ChatRoom.Type.DIRECT),
                chatMessageRepository.count());
    }

    public static final int PAGE_SIZE = 10;

    /**
     * 회원 목록 한 페이지 (10명씩).
     * 검색어가 없으면 가입 순, 있으면 아이디/닉네임이 비슷한 순 (MemberRanker)
     */
    public AdminMemberPage members(String adminUsername, String query, int page) {
        requireAdmin(adminUsername);
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            Page<Member> result = memberRepository.findByWithdrawnAtIsNull(PageRequest.of(Math.max(page, 0), PAGE_SIZE, Sort.by("id")));
            return new AdminMemberPage(result.getContent().stream().map(AdminMemberResponse::from).toList(),
                    result.getNumber(), PAGE_SIZE, result.getTotalElements(), Math.max(1, result.getTotalPages()));
        }
        List<AdminMemberResponse> ranked = MemberRanker.rank(memberRepository.findByWithdrawnAtIsNull(), q, true).stream()
                .map(AdminMemberResponse::from).toList();
        return AdminMemberPage.of(ranked, page, PAGE_SIZE);
    }

    @Transactional
    public AdminMemberResponse changeRole(String adminUsername, Long memberId, Role role) {
        Member target = findTarget(requireAdmin(adminUsername), memberId, "권한");
        target.changeRole(role);
        return AdminMemberResponse.from(target);
    }

    /** 정지 / 해제. 관리자는 정지할 수 없음 (먼저 USER로 바꿔야 함) */
    @Transactional
    public AdminMemberResponse changeSuspended(String adminUsername, Long memberId, boolean suspended) {
        Member target = findTarget(requireAdmin(adminUsername), memberId, "정지 상태");
        if (suspended && target.isAdmin()) {
            throw new IllegalArgumentException("관리자는 정지할 수 없습니다. 먼저 권한을 USER로 바꾸세요");
        }
        target.changeSuspended(suspended);
        return AdminMemberResponse.from(target);
    }

    private Member requireAdmin(String username) {
        Member admin = username == null ? null : memberRepository.findByUsername(username).orElse(null);
        if (admin == null || !admin.isAdmin()) {
            throw new AccessDeniedException("관리자만 사용할 수 있습니다");
        }
        return admin;
    }

    private Member findTarget(Member admin, Long memberId, String what) {
        Member target = memberRepository.findById(memberId)
                .filter(m -> !m.isWithdrawn())
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + memberId));
        if (target.getId().equals(admin.getId())) {
            throw new IllegalArgumentException("내 " + what + "는 바꿀 수 없습니다");
        }
        return target;
    }
}
