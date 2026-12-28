package io.github.jihu1130.flowchat.global.security;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordAttemptLimiterTest {

    /** 시간을 마음대로 옮길 수 있는 시계 */
    static class TestClock extends Clock {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");

        @Override public Instant instant() { return now; }
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
    }

    final TestClock clock = new TestClock();
    final PasswordAttemptLimiter limiter = new PasswordAttemptLimiter(clock);

    private long allowed(String key, int times) {
        return IntStream.range(0, times).filter(i -> limiter.tryAttempt(key)).count();
    }

    @Test
    @DisplayName("5번까지 되고, 막힌 동안 계속 시도해도 5분 뒤에는 풀린다")
    void locksThenUnlocks() {
        assertThat(allowed("a", 8)).isEqualTo(5);
        clock.now = clock.now.plus(Duration.ofMinutes(4));
        assertThat(limiter.tryAttempt("a")).isFalse(); // 이 시도가 시간을 늘리지 않음
        clock.now = clock.now.plus(Duration.ofMinutes(1));
        assertThat(allowed("a", 8)).isEqualTo(5);
    }

    @Test
    @DisplayName("성공하면 처음부터 다시 세고, 다른 아이디·다른 주소에는 영향이 없다")
    void resetAndIsolation() {
        String key = PasswordAttemptLimiter.loginKey("alice", "1.1.1.1");
        assertThat(allowed(key, 4)).isEqualTo(4);
        limiter.succeeded(key);
        assertThat(allowed(key, 6)).isEqualTo(5);

        assertThat(limiter.tryAttempt(PasswordAttemptLimiter.loginKey("alice", "2.2.2.2"))).isTrue();
        assertThat(limiter.tryAttempt(PasswordAttemptLimiter.loginKey("bobby", "1.1.1.1"))).isTrue();
        assertThat(limiter.tryAttempt(PasswordAttemptLimiter.loginKey(" ALICE ", "1.1.1.1"))).isFalse();
    }

    @Test
    @DisplayName("동시에 여러 번 보내도 5번만 통과한다")
    void concurrent() {
        assertThat(IntStream.range(0, 200).parallel().filter(i -> limiter.tryAttempt("a")).count()).isEqualTo(5);
    }

    @Test
    @DisplayName("기록 개수는 정해진 만큼만 쌓인다")
    void bounded() {
        IntStream.range(0, PasswordAttemptLimiter.MAX_ENTRIES + 500).forEach(i -> limiter.tryAttempt("k" + i));
        assertThat(limiter.size()).isEqualTo(PasswordAttemptLimiter.MAX_ENTRIES);
    }
}
