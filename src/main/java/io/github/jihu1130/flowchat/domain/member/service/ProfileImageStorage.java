package io.github.jihu1130.flowchat.domain.member.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 프로필 사진 파일 저장소 (로컬 디스크: {app.upload-dir}/profile/).
 *
 * 보안:
 * - 파일 이름/확장자를 믿지 않고 실제 파일 앞부분(매직 바이트)으로 PNG/JPEG/GIF/WEBP만 허용
 *   (SVG·HTML 등 스크립트가 들어갈 수 있는 형식 차단)
 * - 저장 이름은 서버가 만든 무작위 UUID → 경로 조작(../) 불가, 다른 사람 파일 덮어쓰기 불가
 */
@Component
public class ProfileImageStorage {

    public static final long MAX_SIZE = 2 * 1024 * 1024; // 2MB
    private static final Pattern SAFE_NAME = Pattern.compile("^[0-9a-f\\-]{36}\\.(png|jpg|gif|webp)$");

    private final Path profileDir;

    public ProfileImageStorage(@Value("${app.upload-dir:uploads}") String uploadDir) {
        this.profileDir = Path.of(uploadDir).toAbsolutePath().normalize().resolve("profile");
    }

    /** 정적 리소스로 내보낼 폴더 (WebMvcConfig에서 /uploads/profile/** 로 연결) */
    public Path getProfileDir() {
        return profileDir;
    }

    /** 검증 후 저장하고 저장된 파일명 반환 */
    public String save(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("이미지 파일을 선택하세요");
        }
        if (file.getSize() > MAX_SIZE) {
            throw new IllegalArgumentException("이미지는 2MB 이하여야 합니다");
        }
        try {
            byte[] head = new byte[12];
            int read;
            try (InputStream in = file.getInputStream()) {
                read = in.readNBytes(head, 0, head.length);
            }
            String ext = detectExtension(head, read);
            if (ext == null) {
                throw new IllegalArgumentException("PNG, JPG, GIF, WEBP 이미지만 올릴 수 있습니다");
            }

            Files.createDirectories(profileDir);
            String name = UUID.randomUUID() + "." + ext;
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, profileDir.resolve(name));
            }
            return name;
        } catch (IOException e) {
            throw new UncheckedIOException("이미지를 저장하지 못했습니다", e);
        }
    }

    /** 저장된 파일 삭제 (없거나 이름이 이상하면 무시) */
    public void delete(String name) {
        if (name == null || !SAFE_NAME.matcher(name).matches()) {
            return;
        }
        try {
            Files.deleteIfExists(profileDir.resolve(name));
        } catch (IOException ignored) {
            // 파일 정리 실패는 서비스 동작에 영향 없음
        }
    }

    /** 파일 앞부분으로 이미지 형식 판별 */
    public static String detectExtension(byte[] h, int len) {
        if (len >= 8 && (h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G') return "png";
        if (len >= 3 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF) return "jpg";
        if (len >= 6 && h[0] == 'G' && h[1] == 'I' && h[2] == 'F' && h[3] == '8') return "gif";
        if (len >= 12 && h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F'
                && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P') return "webp";
        return null;
    }
}
