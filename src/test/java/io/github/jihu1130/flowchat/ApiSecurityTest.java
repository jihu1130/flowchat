package io.github.jihu1130.flowchat;

import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import io.github.jihu1130.flowchat.domain.message.dto.ChatSendRequest;
import io.github.jihu1130.flowchat.domain.message.service.ChatMessageService;
import io.github.jihu1130.flowchat.domain.room.dto.RoomCreateRequest;
import io.github.jihu1130.flowchat.domain.room.service.ChatRoomService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.authenticated;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** HTTP 요청 단위로 보안 설정 + 컨트롤러 + 예외 처리를 함께 검증 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ApiSecurityTest {

    @Autowired MockMvc mvc;
    @Autowired MemberService memberService;
    @Autowired MemberRepository memberRepository;
    @Autowired ChatRoomService chatRoomService;
    @Autowired ChatMessageService chatMessageService;

    @BeforeEach
    void setUp() {
        memberService.signup(new SignupRequest("owner", "방장", "password123"));
        memberService.signup(new SignupRequest("guest", "손님", "password123"));
    }

    // ---------- 로그인 / 회원가입 ----------

    @Test
    @DisplayName("로그인하지 않으면 채팅 화면(/chat.html)과 API 모두 로그인 화면으로 보낸다")
    void notLoggedIn_redirectsToLogin() throws Exception {
        mvc.perform(get("/chat.html")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/api/rooms")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/api/me/profile")).andExpect(status().is3xxRedirection()); // /api/me 아래 다른 경로는 그대로 막힘
    }

    @Test
    @DisplayName("소개 페이지(/), 로그인/가입 화면, 정적 리소스는 로그인 없이 열린다")
    void publicPages() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk());
        mvc.perform(get("/index.html")).andExpect(status().isOk());
        mvc.perform(get("/login")).andExpect(status().isOk());
        mvc.perform(get("/signup")).andExpect(status().isOk());
        mvc.perform(get("/css/auth.css")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("소개 페이지가 쓰는 GET /api/me: 로그인 안 했으면 204, 했으면 내 정보")
    void me_forLanding() throws Exception {
        mvc.perform(get("/api/me")).andExpect(status().isNoContent());
        mvc.perform(get("/api/me").with(user("owner")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("owner"));
    }

    @Test
    @DisplayName("짧은 주소 /chat: 로그인했으면 채팅 화면(/chat.html), 안 했으면 로그인 화면")
    void chatShortcut() throws Exception {
        mvc.perform(get("/chat")).andExpect(status().is3xxRedirection()).andExpect(redirectedUrl("/login"));
        mvc.perform(get("/chat").with(user("owner"))).andExpect(status().isOk()).andExpect(forwardedUrl("/chat.html"));
    }

    @Test
    @DisplayName("가입한 계정으로 로그인하면 채팅 화면(/chat.html)으로 이동한다")
    void login_success() throws Exception {
        mvc.perform(formLogin("/login").user("owner").password("password123"))
                .andExpect(authenticated().withUsername("owner"))
                .andExpect(redirectedUrl("/chat.html"));
    }

    @Test
    @DisplayName("비밀번호가 틀리면 로그인 화면으로 돌아가 오류를 표시한다")
    void login_wrongPassword() throws Exception {
        mvc.perform(formLogin("/login").user("owner").password("wrong-password"))
                .andExpect(unauthenticated())
                .andExpect(redirectedUrl("/login?error"));
    }

    @Test
    @DisplayName("회원가입 폼 제출 → 가입 완료 후 로그인 화면으로 이동")
    void signup_form() throws Exception {
        mvc.perform(post("/signup").with(csrf())
                        .param("username", "newbie")
                        .param("nickname", "새내기")
                        .param("password", "password123"))
                .andExpect(redirectedUrl("/login?signup"));

        assertThat(memberRepository.existsByUsername("newbie")).isTrue();
    }

    @Test
    @DisplayName("회원가입 입력이 잘못되면 가입 화면에 오류 메시지를 보여주고 저장하지 않는다")
    void signup_invalid() throws Exception {
        mvc.perform(post("/signup").with(csrf())
                        .param("username", "newbie")
                        .param("nickname", "새내기")
                        .param("password", "short"))
                .andExpect(status().isOk())
                .andExpect(view().name("signup"))
                .andExpect(model().attribute("error", "비밀번호는 8자 이상이어야 합니다"));

        assertThat(memberRepository.existsByUsername("newbie")).isFalse();
    }

    @Test
    @DisplayName("중복 아이디로 가입하면 가입 화면에 오류 메시지")
    void signup_duplicate() throws Exception {
        mvc.perform(post("/signup").with(csrf())
                        .param("username", "owner")
                        .param("nickname", "가짜방장")
                        .param("password", "password123"))
                .andExpect(view().name("signup"))
                .andExpect(model().attribute("error", "이미 사용 중인 아이디입니다"));
    }

    @Test
    @DisplayName("CSRF 토큰 없는 회원가입 폼 제출은 거부된다")
    void signup_withoutCsrf() throws Exception {
        mvc.perform(post("/signup")
                        .param("username", "newbie")
                        .param("nickname", "새내기")
                        .param("password", "password123"))
                .andExpect(status().isForbidden());
    }

    // ---------- REST API ----------

    @Test
    @DisplayName("GET /api/members/search: 비슷한 아이디 순 목록 (관계 포함), 없으면 빈 목록")
    void memberSearch() throws Exception {
        mvc.perform(get("/api/members/search").param("query", "guest").with(user("owner")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].member.username").value("guest"))
                .andExpect(jsonPath("$[0].relation").value("NONE"));

        mvc.perform(get("/api/members/search").param("query", "zzzz").with(user("owner")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    @DisplayName("관리자 페이지(/admin)는 관리자만 열 수 있다")
    void adminPage_onlyAdmin() throws Exception {
        mvc.perform(get("/admin").with(user("owner").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(get("/admin.html").with(user("owner").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(get("/admin").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(forwardedUrl("/admin.html"));
    }

    @Test
    @DisplayName("GET /api/me 는 로그인한 사용자 정보를 돌려준다")
    void me() throws Exception {
        mvc.perform(get("/api/me").with(user("owner")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("owner"))
                .andExpect(jsonPath("$.nickname").value("방장"));
    }

    @Test
    @DisplayName("POST /api/rooms 는 201과 함께 만든 방을 돌려준다")
    void createRoom() throws Exception {
        Long ownerId = memberService.getMe("owner").id();

        mvc.perform(post("/api/rooms").with(user("owner"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"스터디\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("스터디"))
                .andExpect(jsonPath("$.ownerId").value(ownerId));
    }

    @Test
    @DisplayName("방 이름이 비었거나 30자를 넘으면 400 + 오류 메시지")
    void createRoom_invalid() throws Exception {
        mvc.perform(post("/api/rooms").with(user("owner"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("방 이름을 입력하세요"));

        mvc.perform(post("/api/rooms").with(user("owner"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + "가".repeat(31) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("30자")));
    }

    @Test
    @DisplayName("남의 방을 삭제하면 403, 내 방은 204")
    void deleteRoom() throws Exception {
        Long roomId = chatRoomService.create(RoomCreateRequest.publicRoom("방장의방"), "owner").room().id();
        chatRoomService.join(roomId, "guest"); // 참여자여도 방장이 아니면 삭제 불가

        mvc.perform(delete("/api/rooms/" + roomId).with(user("guest")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("방장만 삭제할 수 있습니다"));

        mvc.perform(delete("/api/rooms/" + roomId).with(user("owner")))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("메시지 조회 API: before/size 파라미터로 페이징, 잘못된 size는 400")
    void messages_paging() throws Exception {
        Long roomId = chatRoomService.create(new RoomCreateRequest("대화방"), "owner").room().id();
        for (int i = 1; i <= 5; i++) {
            chatMessageService.send("owner", new ChatSendRequest(roomId, "m" + i));
        }

        String json = mvc.perform(get("/api/rooms/" + roomId + "/messages?size=2").with(user("owner")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].content").value("m4"))
                .andExpect(jsonPath("$[1].content").value("m5"))
                .andReturn().getResponse().getContentAsString();
        long oldestId = Long.parseLong(json.replaceAll("(?s)^\\[\\{\"id\":(\\d+).*", "$1"));

        mvc.perform(get("/api/rooms/" + roomId + "/messages?size=2&before=" + oldestId).with(user("owner")))
                .andExpect(jsonPath("$[0].content").value("m2"))
                .andExpect(jsonPath("$[1].content").value("m3"));

        mvc.perform(get("/api/rooms/" + roomId + "/messages?size=500").with(user("owner")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("size")));
    }

    @Test
    @DisplayName("안 읽은 수: 방 목록에 unreadCount, PUT /read 후 0, 잘못된 요청은 400")
    void unreadAndMarkRead() throws Exception {
        Long roomId = chatRoomService.create(new RoomCreateRequest("읽음방"), "owner").room().id();
        chatMessageService.send("guest", new ChatSendRequest(roomId, "안녕"));
        Long lastId = chatMessageService.send("guest", new ChatSendRequest(roomId, "거기 있어요?")).id();

        mvc.perform(get("/api/rooms").with(user("owner")))
                .andExpect(jsonPath("$[?(@.id == " + roomId + ")].unreadCount").value(2));

        mvc.perform(put("/api/rooms/" + roomId + "/read").with(user("owner"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"messageId\":" + lastId + "}"))
                .andExpect(status().isNoContent());

        mvc.perform(get("/api/rooms").with(user("owner")))
                .andExpect(jsonPath("$[?(@.id == " + roomId + ")].unreadCount").value(0));

        mvc.perform(put("/api/rooms/" + roomId + "/read").with(user("owner"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("messageId를 입력하세요"));
    }

    @Test
    @DisplayName("GET /api/rooms/{id}/presence: 참여자 온라인/오프라인 목록, 없는 방은 404")
    void presence() throws Exception {
        Long roomId = chatRoomService.create(new RoomCreateRequest("접속자방"), "owner").room().id();

        mvc.perform(get("/api/rooms/" + roomId + "/presence").with(user("owner")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roomId").value(roomId))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.members[0].username").value("owner"));

        mvc.perform(get("/api/rooms/9999/presence").with(user("owner")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("없는 방의 메시지를 조회하면 404 + 오류 메시지")
    void messages_unknownRoom() throws Exception {
        mvc.perform(get("/api/rooms/9999/messages").with(user("owner")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message", containsString("채팅방을 찾을 수 없습니다")));
    }
}
