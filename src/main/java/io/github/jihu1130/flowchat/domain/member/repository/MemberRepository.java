package io.github.jihu1130.flowchat.domain.member.repository;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.entity.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MemberRepository extends JpaRepository<Member, Long> {

    Optional<Member> findByUsername(String username);

    boolean existsByUsername(String username);

    /** 관리자 회원 목록: 아이디 또는 닉네임에 검색어 포함 */
    List<Member> findByUsernameContainingIgnoreCaseOrNicknameContainingIgnoreCaseOrderByIdAsc(String username, String nickname);

    List<Member> findAllByOrderByIdAsc();

    long countByRole(Role role);

    long countBySuspendedTrue();

    boolean existsByUsernameAndSuspendedTrue(String username);
}
