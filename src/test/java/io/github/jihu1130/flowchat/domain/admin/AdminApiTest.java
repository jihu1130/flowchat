package io.github.jihu1130.flowchat.domain.admin;

import io.github.jihu1130.flowchat.domain.friend.service.FriendService;
import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.entity.Role;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import io.github.jihu1130.flowchat.domain.message.dto.ChatSendRequest;
import io.github.jihu1130.flowchat.domain.message.dto.MessageResponse;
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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.response.SecurityMockMvcResultMatchers.unauthenticated;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 관리자 기능: 관리 API 권한, 권한 변경/정지 규칙, 공개 방·메시지 관리 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AdminApiTest {

    @Autowired MockMvc mvc;
    @Autowired MemberService memberService;
    @Autowired MemberRepository memberRepository;
    @Autowired FriendService friendService;
    @Autowired ChatRoomService chatRoomService;
    @Autowired ChatMessageService chatMessageService;

    Long adminId;
    Long aliceId;

    @BeforeEach
    void setUp() {
        // admin 계정은 앱 시작 시 AdminAccountInitializer가 만들어 둠
        adminId = memberRepository.findByUsername("admin").orElseThrow().getId();
        memberService.signup(new SignupRequest("alice", "앨리스", "password123"));
        memberService.signup(new SignupRequest("bob", "밥", "password123"));
        aliceId = memberRepository.findByUsername("alice").orElseThrow().getId();
    }

    // ---------- 관리 API 권한 ----------

    @Test
    @DisplayName("일반 회원은 관리 API에 접근할 수 없다 (403)")
    void nonAdmin_forbidden() throws Exception {
        mvc.perform(get("/api/admin/stats").with(user("alice").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/members").with(user("alice").roles("USER"))).andExpect(status().isForbidden());
        mvc.perform(patch("/api/admin/members/" + aliceId + "/suspended").with(user("alice").roles("USER"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"suspended\":true}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("세션에 ADMIN이 남아 있어도 DB에서 관리자가 아니면 거부 (권한 해제 직후 대비)")
    void staleAdminSession_forbidden() throws Exception {
        mvc.perform(get("/api/admin/stats").with(user("alice").roles("ADMIN"))).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("세션의 권한이 옛날 값(USER)이어도 DB에서 관리자면 관리 화면에 들어갈 수 있다")
    void staleUserSession_butAdminInDb_allowed() throws Exception {
        // 권한 기능 전에 로그인했거나, 재시작 후에도 남은 세션 (devtools) — 예전엔 403
        mvc.perform(get("/admin").with(user("admin").roles("USER"))).andExpect(status().isOk());
        mvc.perform(get("/api/admin/stats").with(user("admin").roles("USER"))).andExpect(status().isOk());
    }

    @Test
    @DisplayName("정지된 관리자 계정(DB 직접 변경 등)은 관리 화면 불가")
    void suspendedAdmin_forbidden() throws Exception {
        memberRepository.findByUsername("admin").orElseThrow().changeSuspended(true);
        mvc.perform(get("/api/admin/stats").with(user("admin").roles("ADMIN"))).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("관리자는 통계와 회원 목록(검색 포함)을 볼 수 있다")
    void admin_statsAndMembers() throws Exception {
        chatRoomService.create(RoomCreateRequest.publicRoom("자유"), "alice").room();

        mvc.perform(get("/api/admin/stats").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.members").value(3))
                .andExpect(jsonPath("$.admins").value(1))
                .andExpect(jsonPath("$.publicRooms").value(1));

        mvc.perform(get("/api/admin/members").param("query", "앨리").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].username").value("alice"))
                .andExpect(jsonPath("$.content[0].role").value("USER"))
                .andExpect(jsonPath("$.content[0].suspended").value(false));
    }

    @Test
    @DisplayName("/api/me 에 권한이 포함된다")
    void me_includesRole() throws Exception {
        mvc.perform(get("/api/me").with(user("admin").roles("ADMIN"))).andExpect(jsonPath("$.role").value("ADMIN"));
        mvc.perform(get("/api/me").with(user("alice").roles("USER"))).andExpect(jsonPath("$.role").value("USER"));
    }

    @Test
    @DisplayName("회원 목록은 10명씩 페이지로 나뉜다 (가입 순)")
    void members_paged() throws Exception {
        for (int i = 1; i <= 10; i++) {
            memberService.signup(new SignupRequest("user" + i, "회원" + i, "password123"));
        }
        // admin + alice + bob + user1~10 = 13명 → 2페이지
        mvc.perform(get("/api/admin/members").with(user("admin").roles("ADMIN")))
                .andExpect(jsonPath("$.content.length()").value(10))
                .andExpect(jsonPath("$.content[0].username").value("admin"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.totalElements").value(13))
                .andExpect(jsonPath("$.totalPages").value(2));
        mvc.perform(get("/api/admin/members").param("page", "1").with(user("admin").roles("ADMIN")))
                .andExpect(jsonPath("$.content.length()").value(3))
                .andExpect(jsonPath("$.page").value(1));
    }

    @Test
    @DisplayName("관리자 검색도 비슷한 순 (앞부분 → 오타, 오타끼리는 전체가 덜 다른 쪽 먼저)")
    void members_searchRanked() throws Exception {
        memberService.signup(new SignupRequest("abcd", "에이", "password123"));
        memberService.signup(new SignupRequest("abxd", "비", "password123"));
        // abd: 한 글자 차이인 abcd·abxd가 먼저, a_d 부분만 비슷한 admin은 뒤
        mvc.perform(get("/api/admin/members").param("query", "abd").with(user("admin").roles("ADMIN")))
                .andExpect(jsonPath("$.content[0].username").value("abcd"))
                .andExpect(jsonPath("$.content[1].username").value("abxd"))
                .andExpect(jsonPath("$.content[2].username").value("admin"));
        mvc.perform(get("/api/admin/members").param("query", "abc").with(user("admin").roles("ADMIN")))
                .andExpect(jsonPath("$.content[0].username").value("abcd"));
    }

    // ---------- 권한 변경 / 정지 ----------

    @Test
    @DisplayName("관리자는 다른 회원의 권한을 바꿀 수 있다")
    void changeRole() throws Exception {
        mvc.perform(patch("/api/admin/members/" + aliceId + "/role").with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));
        assertThat(memberRepository.findById(aliceId).orElseThrow().getRole()).isEqualTo(Role.ADMIN);
    }

    @Test
    @DisplayName("내 권한 변경, 나 자신 정지, 관리자 정지는 막는다 (400)")
    void forbiddenChanges() throws Exception {
        mvc.perform(patch("/api/admin/members/" + adminId + "/role").with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"USER\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/admin/members/" + adminId + "/suspended").with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"suspended\":true}"))
                .andExpect(status().isBadRequest());

        memberRepository.findById(aliceId).orElseThrow().changeRole(Role.ADMIN);
        mvc.perform(patch("/api/admin/members/" + aliceId + "/suspended").with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"suspended\":true}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("정지된 회원은 로그인할 수 없고(/login?suspended), 해제하면 다시 로그인된다")
    void suspend_blocksLogin() throws Exception {
        mvc.perform(patch("/api/admin/members/" + aliceId + "/suspended").with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"suspended\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suspended").value(true));

        mvc.perform(formLogin("/login").user("alice").password("password123"))
                .andExpect(unauthenticated())
                .andExpect(redirectedUrl("/login?suspended"));

        mvc.perform(patch("/api/admin/members/" + aliceId + "/suspended").with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"suspended\":false}"))
                .andExpect(status().isOk());
        mvc.perform(formLogin("/login").user("alice").password("password123"))
                .andExpect(redirectedUrl("/chat.html"));
    }

    // ---------- 공개 방 / 메시지 관리 ----------

    @Test
    @DisplayName("관리자는 남이 만든 공개 방을 삭제할 수 있다")
    void admin_deletesPublicRoom() throws Exception {
        Long roomId = chatRoomService.create(RoomCreateRequest.publicRoom("자유"), "alice").room().id();
        chatRoomService.join(roomId, "bob");

        mvc.perform(delete("/api/rooms/" + roomId).with(user("admin").roles("ADMIN"))).andExpect(status().isNoContent());
        mvc.perform(delete("/api/rooms/" + roomId).with(user("bob").roles("USER"))).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("일반 회원은 여전히 남의 공개 방을 삭제할 수 없다")
    void user_cannotDeleteOthersRoom() throws Exception {
        Long roomId = chatRoomService.create(RoomCreateRequest.publicRoom("자유"), "alice").room().id();
        chatRoomService.join(roomId, "bob");
        mvc.perform(delete("/api/rooms/" + roomId).with(user("bob").roles("USER"))).andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("관리자도 남의 1:1 방은 볼 수도, 지울 수도 없다")
    void admin_cannotTouchDirectRoom() throws Exception {
        friendService.sendRequest("alice", "bob");
        friendService.accept("bob", friendService.requests("bob").received().get(0).requestId());
        Long bobId = memberRepository.findByUsername("bob").map(Member::getId).orElseThrow();
        Long roomId = chatRoomService.openDirect("alice", bobId).forMe().id();
        MessageResponse m = chatMessageService.send("alice", new ChatSendRequest(roomId, "비밀"));

        mvc.perform(delete("/api/rooms/" + roomId).with(user("admin").roles("ADMIN"))).andExpect(status().isNotFound());
        mvc.perform(delete("/api/rooms/" + roomId + "/messages/" + m.id()).with(user("admin").roles("ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("관리자는 공개 방의 다른 사람 메시지를 삭제할 수 있지만, 수정은 못 한다")
    void admin_deletesMessage() throws Exception {
        Long roomId = chatRoomService.create(RoomCreateRequest.publicRoom("자유"), "alice").room().id();
        chatRoomService.join(roomId, "bob");
        MessageResponse m = chatMessageService.send("alice", new ChatSendRequest(roomId, "스팸"));

        mvc.perform(patch("/api/rooms/" + roomId + "/messages/" + m.id()).with(user("admin").roles("ADMIN"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"바꿈\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/rooms/" + roomId + "/messages/" + m.id()).with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deleted").value(true));
        // 일반 회원은 남의 메시지 삭제 불가
        MessageResponse m2 = chatMessageService.send("alice", new ChatSendRequest(roomId, "안녕"));
        mvc.perform(delete("/api/rooms/" + roomId + "/messages/" + m2.id()).with(user("bob").roles("USER")))
                .andExpect(status().isForbidden());
    }
}
