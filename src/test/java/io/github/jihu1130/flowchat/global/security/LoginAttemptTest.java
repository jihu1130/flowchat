package io.github.jihu1130.flowchat.global.security;

import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 비밀번호를 여러 번 틀리면 잠시 막힘: 로그인, 비밀번호 변경, 탈퇴 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class LoginAttemptTest {

    private static final String LOCKED = "/login?error&locked";

    @Autowired MockMvc mvc;
    @Autowired MemberService memberService;

    String username;

    @BeforeEach
    void setUp() {
        username = "l" + System.nanoTime() % 1_000_000_000L; // 횟수는 DB와 달리 롤백되지 않으므로 매번 다른 아이디
        memberService.signup(new SignupRequest(username, "회원", "password123"));
    }

    private void login(String name, String password, String expected) throws Exception {
        mvc.perform(formLogin("/login").user(name).password(password)).andExpect(redirectedUrl(expected));
    }

    @Test
    @DisplayName("5번 틀리면 맞는 비밀번호도 막히고, 다른 주소에서는 로그인된다")
    void locked() throws Exception {
        for (int i = 0; i < 5; i++) {
            login(username, "wrong", "/login?error");
        }
        login(username, "password123", LOCKED);

        mvc.perform(post("/login").with(csrf()).with(r -> { r.setRemoteAddr("10.0.0.9"); return r; })
                .param("username", username).param("password", "password123")).andExpect(redirectedUrl("/chat.html"));
    }

    @Test
    @DisplayName("중간에 로그인하면 횟수가 0이 된다")
    void successResets() throws Exception {
        for (int round = 0; round < 2; round++) {
            for (int i = 0; i < 4; i++) {
                login(username, "wrong", "/login?error");
            }
            login(username, "password123", "/chat.html");
        }
    }

    @Test
    @DisplayName("없는 아이디도 똑같이 막힌다 (아이디가 있는지 드러나지 않게)")
    void unknownUser() throws Exception {
        String unknown = "no" + username;
        for (int i = 0; i < 5; i++) {
            login(unknown, "wrong", "/login?error");
        }
        login(unknown, "wrong", LOCKED);
    }

    @Test
    @DisplayName("비밀번호 변경과 탈퇴의 비밀번호 확인도 합쳐서 5번 틀리면 429")
    void confirmPassword() throws Exception {
        for (int i = 0; i < 3; i++) {
            changePassword("wrong").andExpect(status().isBadRequest());
        }
        for (int i = 0; i < 2; i++) {
            withdraw("wrong").andExpect(status().isBadRequest());
        }
        changePassword("password123").andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.message").isNotEmpty());
        withdraw("password123").andExpect(status().isTooManyRequests());
        login(username, "password123", "/chat.html"); // 로그인과는 따로 셈
    }

    private org.springframework.test.web.servlet.ResultActions changePassword(String current) throws Exception {
        return mvc.perform(put("/api/me/password").with(user(username)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"" + current + "\",\"newPassword\":\"newpassword1\"}"));
    }

    private org.springframework.test.web.servlet.ResultActions withdraw(String password) throws Exception {
        return mvc.perform(post("/api/me/withdraw").with(user(username)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"" + password + "\"}"));
    }
}
