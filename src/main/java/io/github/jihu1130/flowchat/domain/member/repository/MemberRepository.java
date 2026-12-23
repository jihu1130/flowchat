package io.github.jihu1130.flowchat.domain.member.repository;

import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.entity.Role;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MemberRepository extends JpaRepository<Member, Long> {

    Optional<Member> findByUsername(String username);

    boolean existsByUsername(String username);

    long countByRole(Role role);

    long countBySuspendedTrue();

    boolean existsByUsernameAndSuspendedTrue(String username);
}
