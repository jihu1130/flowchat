package io.github.jihu1130.flowchat.global.security;

/** 비밀번호를 여러 번 틀려 잠시 막힘 → 429 */
public class TooManyAttemptsException extends RuntimeException {

    public TooManyAttemptsException(String message) {
        super(message);
    }
}
