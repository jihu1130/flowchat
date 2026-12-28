package io.github.jihu1130.flowchat.global.security;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * 비밀번호를 끝없이 넣어 보는 것을 막음: 연속 5번 틀리면 5분 동안 더 시도할 수 없음. 맞으면 바로 0으로.
 *
 * - 로그인은 "아이디 + 접속 주소"별로 셈 → 다른 사람이 일부러 틀려서 내 계정을 잠그기 어렵게
 * - 확인하기 전에 먼저 셈 → 한꺼번에 여러 요청을 보내도 5번까지만 통과
 * - 막힌 동안의 시도는 시간을 늘리지 않음
 * - 메모리에만 기록 (서버를 다시 켜면 초기화). 서버를 여러 대로 늘리면 공용 저장소로 바꿔야 함
 */
@Component
public class PasswordAttemptLimiter {

    public static final int MAX_ATTEMPTS = 5;
    public static final Duration LOCK_TIME = Duration.ofMinutes(5);
    /** 없는 아이디를 마구 넣어도 메모리가 계속 늘지 않게 오래된 기록부터 버림 */
    static final int MAX_ENTRIES = 10_000;
    private static final int MAX_NAME_LENGTH = 50;

    private record Attempts(int count, Instant lastAt) {
    }

    private final Clock clock;
    private final Map<String, Attempts> attempts = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Attempts> eldest) {
            return size() > MAX_ENTRIES;
        }
    };

    @Autowired
    public PasswordAttemptLimiter() {
        this(Clock.systemUTC());
    }

    PasswordAttemptLimiter(Clock clock) {
        this.clock = clock;
    }

    public static String loginKey(String username, String address) {
        return "login|" + address + "|" + normalize(username);
    }

    /** 로그인한 사람이 비밀번호 변경·탈퇴에서 현재 비밀번호를 확인할 때 */
    public static String confirmKey(String username) {
        return "confirm|" + normalize(username);
    }

    /** 이번 시도를 세고, 시도해도 되면 true */
    public synchronized boolean tryAttempt(String key) {
        Instant now = clock.instant();
        Attempts before = attempts.get(key);
        if (before == null || !now.isBefore(before.lastAt().plus(LOCK_TIME))) {
            attempts.put(key, new Attempts(1, now));
            return true;
        }
        if (before.count() >= MAX_ATTEMPTS) {
            return false;
        }
        attempts.put(key, new Attempts(before.count() + 1, now));
        return true;
    }

    /** tryAttempt와 같지만 막혔으면 예외 (REST: 429) */
    public void requireAttempt(String key) {
        if (!tryAttempt(key)) {
            throw new TooManyAttemptsException("비밀번호를 여러 번 틀렸습니다. " + LOCK_TIME.toMinutes() + "분 뒤에 다시 시도하세요");
        }
    }

    public synchronized void succeeded(String key) {
        attempts.remove(key);
    }

    synchronized int size() {
        return attempts.size();
    }

    private static String normalize(String username) {
        String name = username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
        return name.length() <= MAX_NAME_LENGTH ? name : name.substring(0, MAX_NAME_LENGTH);
    }
}
