package io.github.jihu1130.flowchat.domain.message.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 메시지에 붙은 파일 1개 (chat_message 테이블의 attachment_* 컬럼).
 * 첨부가 없는 메시지는 모든 컬럼이 null → ChatMessage.attachment 도 null.
 */
@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Attachment {

    public enum Type { IMAGE, FILE }

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "attachment_type", length = 10)
    private Type type;

    /** 서버 저장 이름 (UUID.확장자) — 경로 조작 불가 */
    @Column(name = "attachment_stored_name", length = 64)
    private String storedName;

    /** 사용자가 올린 원래 파일 이름 (표시/다운로드 이름) */
    @Column(name = "attachment_original_name", length = 255)
    private String originalName;

    @Column(name = "attachment_size")
    private Long size;

    /** 이미지면 image/png 등, 그 밖의 파일은 application/octet-stream */
    @Column(name = "attachment_content_type", length = 100)
    private String contentType;

    public Attachment(Type type, String storedName, String originalName, long size, String contentType) {
        this.type = type;
        this.storedName = storedName;
        this.originalName = originalName;
        this.size = size;
        this.contentType = contentType;
    }

    public boolean isImage() {
        return type == Type.IMAGE;
    }
}
