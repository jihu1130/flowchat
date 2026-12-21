package io.github.jihu1130.flowchat.domain.member.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** signup.html 폼의 username, nickname, password 와 이름이 같아야 자동으로 채워짐 */
public record SignupRequest(
        @NotBlank(message = "아이디를 입력하세요")
        @Size(min = 4, max = 20, message = "아이디는 4~20자여야 합니다")
        @Pattern(regexp = "[a-zA-Z0-9_.]+", message = "아이디는 영문, 숫자, _ . 만 사용할 수 있습니다")
        String username,

        @NotBlank(message = "닉네임을 입력하세요")
        @Size(max = 20, message = "닉네임은 20자 이하여야 합니다")
        String nickname,

        @NotBlank(message = "비밀번호를 입력하세요")
        @Size(min = 8, max = 64, message = "비밀번호는 8자 이상이어야 합니다")
        String password
) {
}
