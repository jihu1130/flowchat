package io.github.jihu1130.flowchat.domain.admin.service;

import io.github.jihu1130.flowchat.domain.admin.dto.AdminMemberResponse;
import io.github.jihu1130.flowchat.domain.admin.dto.AdminStatsResponse;
import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.entity.Role;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.message.repository.ChatMessageRepository;
import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import io.github.jihu1130.flowchat.domain.room.repository.ChatRoomRepository;
import lombok.RequiredArgsConstructor;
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
                memberRepository.count(),
                memberRepository.countByRole(Role.ADMIN),
                memberRepository.countBySuspendedTrue(),
                chatRoomRepository.countByType(ChatRoom.Type.GROUP),
                chatRoomRepository.countByType(ChatRoom.Type.DIRECT),
                chatMessageRepository.count());
    }

    /** 회원 목록 (가입 순). query가 있으면 아이디/닉네임 검색 */
    public List<AdminMemberResponse> members(String adminUsername, String query) {
        requireAdmin(adminUsername);
        String q = query == null ? "" : query.trim();
        List<Member> members = q.isEmpty()
                ? memberRepository.findAllByOrderByIdAsc()
                : memberRepository.findByUsernameContainingIgnoreCaseOrNicknameContainingIgnoreCaseOrderByIdAsc(q, q);
        return members.stream().map(AdminMemberResponse::from).toList();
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
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + memberId));
        if (target.getId().equals(admin.getId())) {
            throw new IllegalArgumentException("내 " + what + "는 바꿀 수 없습니다");
        }
        return target;
    }
}
