package io.github.jihu1130.flowchat.global.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.util.Map;

/**
 * 업로드 용량 초과는 컨트롤러에 도달하기 전(멀티파트 해석 단계)에 발생해서
 * @RestController 한정인 GlobalExceptionHandler가 잡지 못함 → 별도로 처리
 */
@RestControllerAdvice
public class UploadExceptionHandler {

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, String>> handleTooLarge(MaxUploadSizeExceededException e) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(Map.of("message", "파일이 너무 큽니다 (채팅 첨부 10MB, 프로필 사진 2MB 이하)"));
    }
}
