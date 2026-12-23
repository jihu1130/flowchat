package io.github.jihu1130.flowchat.domain.member.entity;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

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

    /** 한 줄 소개 (없을 수 있음) */
    @Column(length = 60)
    private String statusMessage;

    /** 프로필 사진 저장 파일명 (업로드 폴더 기준, 없으면 null → 이름 첫 글자 아바타) */
    @Column(length = 100)
    private String profileImage;

    /**
     * 권한. 기존 회원은 USER로 채워지도록 DB 기본값 지정
     * (MySQL enum 타입은 기본값 없이 NOT NULL을 추가하면 첫 값으로 채워지므로 varchar로 저장)
     */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @ColumnDefault("'USER'")
    @Column(nullable = false, length = 10)
    private Role role = Role.USER;

    /** 관리자가 정지한 계정 → 로그인 불가 */
    @ColumnDefault("false")
    @Column(nullable = false)
    private boolean suspended = false;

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

    public void updateProfile(String nickname, String statusMessage) {
        this.nickname = nickname;
        this.statusMessage = (statusMessage == null || statusMessage.isBlank()) ? null : statusMessage;
    }

    /** encodedPassword는 반드시 PasswordEncoder로 암호화한 값 */
    public void changePassword(String encodedPassword) {
        this.password = encodedPassword;
    }

    public void changeRole(Role role) {
        this.role = role;
    }

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    public void changeSuspended(boolean suspended) {
        this.suspended = suspended;
    }

    public void changeProfileImage(String fileName) {
        this.profileImage = fileName;
    }

    /** 프론트에서 쓰는 이미지 주소 (없으면 null) */
    public String getProfileImageUrl() {
        return profileImage == null ? null : "/uploads/profile/" + profileImage;
    }
}
