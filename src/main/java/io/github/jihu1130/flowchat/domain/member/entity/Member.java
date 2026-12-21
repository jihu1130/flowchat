package io.github.jihu1130.flowchat.domain.member.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(name = "member")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Member {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 로그인 아이디 (중복 불가) */
    @Column(nullable = false, unique = true, length = 20)
    private String username;

    /** 암호화된 비밀번호 (원문 저장 금지) */
    @Column(nullable = false)
    private String password;

    /** 채팅에 표시되는 이름 */
    @Column(nullable = false, length = 20)
    private String nickname;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    private Member(String username, String encodedPassword, String nickname) {
        this.username = username;
        this.password = encodedPassword;
        this.nickname = nickname;
    }

    /** password는 반드시 PasswordEncoder로 암호화한 값을 넘길 것 */
    public static Member create(String username, String encodedPassword, String nickname) {
        return new Member(username, encodedPassword, nickname);
    }
}
