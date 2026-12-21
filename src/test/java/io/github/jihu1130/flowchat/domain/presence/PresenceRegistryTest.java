package io.github.jihu1130.flowchat.domain.presence;

import io.github.jihu1130.flowchat.domain.presence.dto.OnlineMember;
import io.github.jihu1130.flowchat.domain.presence.dto.PresenceResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** 스프링 없이 순수 로직만 검증 */
class PresenceRegistryTest {

    final PresenceRegistry registry = new PresenceRegistry();
    final OnlineMember alice = new OnlineMember(1L, "앨리스");
    final OnlineMember bob = new OnlineMember(2L, "밥");

    @Test
    @DisplayName("입장하면 JOIN 알림과 함께 접속자 목록에 추가된다")
    void join() {
        PresenceResponse p = registry.join("s1", "sub-0", 10L, alice).orElseThrow();

        assertThat(p.event()).isEqualTo("JOIN");
        assertThat(p.member()).isEqualTo(alice);
        assertThat(p.members()).containsExactly(alice);
        assertThat(p.version()).isEqualTo(1);
    }

    @Test
    @DisplayName("같은 사람이 탭을 여러 개 열어도 1명이고, JOIN은 처음 한 번만")
    void join_multipleTabs() {
        registry.join("s1", "sub-0", 10L, alice);

        Optional<PresenceResponse> secondTab = registry.join("s2", "sub-0", 10L, alice);

        assertThat(secondTab).isEmpty();
        assertThat(registry.snapshot(10L).members()).containsExactly(alice);
    }

    @Test
    @DisplayName("마지막 탭이 나갈 때만 LEAVE")
    void leave_lastTabOnly() {
        registry.join("s1", "sub-0", 10L, alice);
        registry.join("s2", "sub-0", 10L, alice);

        assertThat(registry.leave("s1", "sub-0")).isEmpty(); // 아직 s2 탭이 남음

        PresenceResponse p = registry.leave("s2", "sub-0").orElseThrow();
        assertThat(p.event()).isEqualTo("LEAVE");
        assertThat(p.member()).isEqualTo(alice);
        assertThat(p.members()).isEmpty();
    }

    @Test
    @DisplayName("방 구독이 아니었던 구독 해제는 무시")
    void leave_unknownSubscription() {
        assertThat(registry.leave("s1", "sub-9")).isEmpty();
    }

    @Test
    @DisplayName("연결이 끊기면 그 세션이 있던 모든 방에서 LEAVE")
    void disconnect() {
        registry.join("s1", "sub-0", 10L, alice);
        registry.join("s1", "sub-1", 20L, alice);
        registry.join("s2", "sub-0", 10L, bob);

        List<PresenceResponse> events = registry.disconnect("s1");

        assertThat(events).extracting(PresenceResponse::roomId).containsExactlyInAnyOrder(10L, 20L);
        assertThat(events).allMatch(e -> e.event().equals("LEAVE") && e.member().equals(alice));
        assertThat(registry.snapshot(10L).members()).containsExactly(bob);
        assertThat(registry.snapshot(20L).members()).isEmpty();
    }

    @Test
    @DisplayName("방마다 접속자가 따로 관리되고, 목록은 닉네임 순")
    void roomsAreSeparate() {
        registry.join("s1", "sub-0", 10L, alice);
        registry.join("s2", "sub-0", 10L, bob);
        registry.join("s3", "sub-0", 20L, bob);

        assertThat(registry.snapshot(10L).members()).containsExactly(bob, alice); // 밥 < 앨리스
        assertThat(registry.snapshot(20L).members()).containsExactly(bob);
    }

    @Test
    @DisplayName("version은 방마다 변화가 있을 때만 1씩 증가")
    void version() {
        assertThat(registry.snapshot(10L).version()).isZero();
        registry.join("s1", "sub-0", 10L, alice);          // 1
        registry.join("s2", "sub-0", 10L, alice);          // 변화 없음
        registry.join("s3", "sub-0", 10L, bob);            // 2
        registry.leave("s3", "sub-0");                     // 3

        assertThat(registry.snapshot(10L).version()).isEqualTo(3);
        assertThat(registry.snapshot(20L).version()).isZero();
    }
}
