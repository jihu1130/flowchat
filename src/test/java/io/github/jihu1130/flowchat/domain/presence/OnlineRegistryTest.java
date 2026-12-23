package io.github.jihu1130.flowchat.domain.presence;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** 온라인 여부 (스프링 없이 단위 테스트) */
class OnlineRegistryTest {

    @Test
    @DisplayName("첫 연결에 온라인, 탭을 여러 개 열어도 한 사람, 마지막 탭을 닫아야 오프라인")
    void multipleTabs() {
        OnlineRegistry registry = new OnlineRegistry();

        assertThat(registry.connect("s1", "alice")).isTrue();   // 오프라인 → 온라인
        assertThat(registry.connect("s2", "alice")).isFalse();  // 이미 온라인
        assertThat(registry.isOnline("alice")).isTrue();

        assertThat(registry.disconnect("s1")).isEmpty();        // 아직 탭 하나 남음
        assertThat(registry.isOnline("alice")).isTrue();
        assertThat(registry.disconnect("s2")).contains("alice"); // 온라인 → 오프라인
        assertThat(registry.isOnline("alice")).isFalse();
    }

    @Test
    @DisplayName("모르는 세션이 끊기거나 같은 세션이 두 번 연결돼도 무시")
    void ignoresUnknown() {
        OnlineRegistry registry = new OnlineRegistry();
        assertThat(registry.disconnect("nope")).isEmpty();
        assertThat(registry.connect("s1", "bob")).isTrue();
        assertThat(registry.connect("s1", "bob")).isFalse();
        assertThat(registry.connect(null, "bob")).isFalse();
        assertThat(registry.isOnline(null)).isFalse();
    }
}
