package io.github.jihu1130.flowchat.domain.message.service;

import io.github.jihu1130.flowchat.domain.member.service.ProfileImageStorage;
import io.github.jihu1130.flowchat.domain.message.entity.Attachment;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 채팅 첨부 파일 저장소 (로컬 디스크: {app.upload-dir}/chat/).
 *
 * - 정적 경로로 공개하지 않음 → 컨트롤러가 방 접근 권한을 확인한 뒤에만 내려줌 (남의 1:1 방 사진 보호)
 * - 이미지 판별은 파일 이름이 아니라 실제 내용(매직 바이트): PNG/JPEG/GIF/WEBP만 IMAGE로 화면에 바로 표시
 * - 그 밖의 파일은 FILE: 항상 다운로드로만 내려줌 (브라우저가 HTML/SVG 등을 실행하지 않도록)
 * - 저장 이름은 서버가 만든 UUID → 경로 조작(../), 덮어쓰기 불가
 */
@Component
public class AttachmentStorage {

    public static final long MAX_SIZE = 10 * 1024 * 1024; // 10MB
    private static final Pattern SAFE_NAME = Pattern.compile("^[0-9a-f\\-]{36}(\\.(png|jpg|gif|webp))?$");
    private static final Map<String, String> IMAGE_TYPES = Map.of(
            "png", "image/png", "jpg", "image/jpeg", "gif", "image/gif", "webp", "image/webp");

    private final Path chatDir;

    public AttachmentStorage(@Value("${app.upload-dir:uploads}") String uploadDir) {
        this.chatDir = Path.of(uploadDir).toAbsolutePath().normalize().resolve("chat");
    }

    /** 검증 후 저장 */
    public Attachment save(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("파일을 선택하세요");
        }
        if (file.getSize() > MAX_SIZE) {
            throw new IllegalArgumentException("파일은 10MB 이하여야 합니다");
        }
        try {
            byte[] head = new byte[12];
            int read;
            try (InputStream in = file.getInputStream()) {
                read = in.readNBytes(head, 0, head.length);
            }
            String ext = ProfileImageStorage.detectExtension(head, read);
            boolean image = ext != null;
            String storedName = UUID.randomUUID() + (image ? "." + ext : "");

            Files.createDirectories(chatDir);
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, chatDir.resolve(storedName));
            }
            return new Attachment(image ? Attachment.Type.IMAGE : Attachment.Type.FILE, storedName,
                    displayName(file.getOriginalFilename(), image ? ext : null), file.getSize(),
                    image ? IMAGE_TYPES.get(ext) : "application/octet-stream");
        } catch (IOException e) {
            throw new UncheckedIOException("파일을 저장하지 못했습니다", e);
        }
    }

    /** 저장된 파일 (없으면 null) */
    public Resource load(String storedName) {
        if (storedName == null || !SAFE_NAME.matcher(storedName).matches()) {
            return null;
        }
        Path path = chatDir.resolve(storedName);
        return Files.isRegularFile(path) ? new FileSystemResource(path) : null;
    }

    public void delete(String storedName) {
        if (storedName == null || !SAFE_NAME.matcher(storedName).matches()) {
            return;
        }
        try {
            Files.deleteIfExists(chatDir.resolve(storedName));
        } catch (IOException ignored) {
            // 파일 정리 실패는 서비스 동작에 영향 없음
        }
    }

    /**
     * DB 변경이 확정(commit)된 뒤에 파일 삭제 → 도중에 실패해 롤백되면 파일은 남아 메시지와 어긋나지 않음.
     * 트랜잭션 밖이면 바로 삭제.
     */
    public void deleteAfterCommit(Collection<String> storedNames) {
        if (storedNames.isEmpty()) {
            return;
        }
        List<String> names = List.copyOf(storedNames);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    names.forEach(AttachmentStorage.this::delete);
                }
            });
        } else {
            names.forEach(this::delete);
        }
    }

    /** 표시용 파일 이름: 경로/제어 문자 제거, 100자 제한. 없으면 "image.png" / "file" */
    static String displayName(String original, String imageExt) {
        String name = original == null ? "" : original;
        name = name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
        name = name.replaceAll("[\\p{Cntrl}\"]", "").strip();
        if (name.length() > 100) {
            int dot = name.lastIndexOf('.');
            String ext = dot > 0 && name.length() - dot <= 10 ? name.substring(dot) : "";
            name = name.substring(0, 100 - ext.length()) + ext;
        }
        if (name.isEmpty()) {
            name = imageExt != null ? "image." + imageExt : "file";
        }
        return name;
    }
}
