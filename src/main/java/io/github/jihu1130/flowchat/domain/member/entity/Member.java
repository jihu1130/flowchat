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

    /**
     * 탈퇴한 시각 (탈퇴하지 않았으면 null).
     * 남은 사람들의 대화가 깨지지 않도록 행은 남기고 개인 정보만 지움
     */
    private LocalDateTime withdrawnAt;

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

    public boolean isWithdrawn() {
        return withdrawnAt != null;
    }

    /**
     * 탈퇴: 아이디·닉네임·소개·사진을 지움. unusablePassword는 아무도 모르는 값을 암호화한 것.
     * 아이디는 "~회원번호"로 바꿈 → ~는 가입할 때 쓸 수 없는 글자라 겹치지 않고, 원래 아이디는 다시 가입할 수 있음
     */
    public void withdraw(String unusablePassword) {
        this.username = "~" + id;
        this.password = unusablePassword;
        this.nickname = "탈퇴한 회원";
        this.statusMessage = null;
        this.profileImage = null;
        this.withdrawnAt = LocalDateTime.now();
    }

    public void changeProfileImage(String fileName) {
        this.profileImage = fileName;
    }

    /** 프론트에서 쓰는 이미지 주소 (없으면 null) */
    public String getProfileImageUrl() {
        return profileImage == null ? null : "/uploads/profile/" + profileImage;
    }
}
