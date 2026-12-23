package io.github.jihu1130.flowchat.domain.member.entity;

/** 회원 권한. Spring Security에는 ROLE_USER / ROLE_ADMIN 으로 전달됨 */
public enum Role {
    USER,
    ADMIN
}
