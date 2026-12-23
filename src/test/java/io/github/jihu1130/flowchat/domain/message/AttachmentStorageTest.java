package io.github.jihu1130.flowchat.domain.message;

import io.github.jihu1130.flowchat.domain.message.entity.Attachment;
import io.github.jihu1130.flowchat.domain.message.service.AttachmentStorage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 첨부 파일 저장소 (스프링 없이 단위 테스트) */
class AttachmentStorageTest {

    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D, 1, 2, 3};

    @TempDir Path dir;

    @Test
    @DisplayName("저장 이름은 서버가 만든 UUID, 표시 이름은 경로·제어 문자를 뺀 원래 이름")
    void savesWithSafeNames() throws Exception {
        AttachmentStorage storage = new AttachmentStorage(dir.toString());
        Attachment a = storage.save(new MockMultipartFile("file", "..\\..\\evil\n.png", "image/png", PNG));

        assertThat(a.getType()).isEqualTo(Attachment.Type.IMAGE);
        assertThat(a.getStoredName()).matches("[0-9a-f\\-]{36}\\.png");
        assertThat(a.getOriginalName()).isEqualTo("evil.png");
        assertThat(Files.readAllBytes(dir.resolve("chat").resolve(a.getStoredName()))).isEqualTo(PNG);
    }

    @Test
    @DisplayName("트랜잭션 밖에서 지우면 바로 삭제, 이상한 이름(경로 조작)은 무시")
    void deletes() {
        AttachmentStorage storage = new AttachmentStorage(dir.toString());
        Attachment a = storage.save(new MockMultipartFile("file", "a.txt", "text/plain", "hi".getBytes()));
        assertThat(storage.load(a.getStoredName())).isNotNull();

        storage.deleteAfterCommit(List.of(a.getStoredName(), "../application.yaml"));
        assertThat(storage.load(a.getStoredName())).isNull();
        assertThat(storage.load("../application.yaml")).isNull();
    }
}
