package io.github.jihu1130.flowchat.domain.member;

import io.github.jihu1130.flowchat.domain.admin.service.AdminService;
import io.github.jihu1130.flowchat.domain.block.service.BlockService;
import io.github.jihu1130.flowchat.domain.friend.service.FriendService;
import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import io.github.jihu1130.flowchat.domain.member.service.WithdrawalService;
import io.github.jihu1130.flowchat.domain.message.dto.ChatSendRequest;
import io.github.jihu1130.flowchat.domain.message.service.ChatMessageService;
import io.github.jihu1130.flowchat.domain.room.dto.RoomCreateRequest;
import io.github.jihu1130.flowchat.domain.room.dto.RoomResponse;
import io.github.jihu1130.flowchat.domain.room.repository.ChatRoomRepository;
import io.github.jihu1130.flowchat.domain.room.service.ChatRoomService;
import io.github.jihu1130.flowchat.domain.room.service.RoomAccessService;
import io.github.jihu1130.flowchat.domain.room.service.SendBlockedException;
import jakarta.persistence.EntityManager;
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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 회원 탈퇴: alice가 탈퇴 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class WithdrawalTest {

    @Autowired MockMvc mvc;
    @Autowired WithdrawalService withdrawalService;
    @Autowired MemberService memberService;
    @Autowired MemberRepository memberRepository;
    @Autowired FriendService friendService;
    @Autowired BlockService blockService;
    @Autowired AdminService adminService;
    @Autowired ChatRoomService chatRoomService;
    @Autowired ChatMessageService chatMessageService;
    @Autowired RoomAccessService roomAccessService;
    @Autowired ChatRoomRepository chatRoomRepository;
    @Autowired EntityManager em;

    Long aliceId;
    Long bobId;
    Long dm;

    @BeforeEach
    void setUp() {
        for (String name : new String[]{"alice", "bobby", "carol"}) {
            memberService.signup(new SignupRequest(name, name, "password123"));
        }
        aliceId = memberService.getMe("alice").id();
        bobId = memberService.getMe("bobby").id();
        friendService.sendRequest("alice", "bobby");
        friendService.accept("bobby", friendService.requests("bobby").received().get(0).requestId());
        friendService.sendRequest("carol", "alice");
        dm = chatRoomService.openDirect("alice", bobId).forMe().id();
    }

    private void sync() {
        em.flush();
        em.clear();
    }

    @Test
    @DisplayName("개인 정보·친구·요청·차단은 지워지고, 원래 아이디로 다시 가입할 수 있다")
    void anonymizes() {
        blockService.block("alice", memberService.getMe("carol").id()); // carol의 요청도 사라짐
        long before = adminService.stats("admin").members();

        var result = withdrawalService.withdraw("alice", "password123");
        sync();

        assertThat(result.friendNotices()).extracting(n -> n.toUsername() + ":" + n.event().type()).containsExactly("bobby:FRIEND_REMOVED");
        Member gone = memberRepository.findById(aliceId).orElseThrow();
        assertThat(gone.isWithdrawn()).isTrue();
        assertThat(gone.getUsername()).isEqualTo("~" + aliceId);
        assertThat(gone.getNickname()).isEqualTo("탈퇴한 회원");
        assertThat(friendService.friends("bobby")).isEmpty();
        assertThat(friendService.search("bobby", "alice")).isEmpty();
        assertThat(adminService.stats("admin").members()).isEqualTo(before - 1);
        assertThatThrownBy(() -> blockService.block("bobby", aliceId)).hasMessageContaining("회원을 찾을 수 없습니다");

        memberService.signup(new SignupRequest("alice", "새 앨리스", "password123"));
        assertThat(memberService.getMe("alice").id()).isNotEqualTo(aliceId);
        assertThat(chatRoomService.findAll("alice")).isEmpty(); // 예전 방은 보이지 않음
    }

    @Test
    @DisplayName("1:1 방과 보낸 메시지는 상대에게 남고, 더 보낼 수는 없다")
    void directRoomStays() {
        chatMessageService.send("alice", new ChatSendRequest(dm, "잘 지내"));

        var result = withdrawalService.withdraw("alice", "password123");
        sync();

        assertThat(result.partnerRooms()).containsOnlyKeys("bobby");
        RoomResponse room = chatRoomService.findAll("bobby").get(0);
        assertThat(room.partner().nickname()).isEqualTo("탈퇴한 회원");
        assertThat(room.sendDisabled()).isEqualTo("WITHDRAWN");
        assertThat(room.lastMessage().preview()).isEqualTo("잘 지내");
        assertThat(room.lastMessage().sender()).isEqualTo("탈퇴한 회원");
        assertThatThrownBy(() -> roomAccessService.requireMember(dm, "bobby")).isInstanceOf(SendBlockedException.class);

        withdrawalService.withdraw("bobby", "password123"); // 둘 다 탈퇴하면 방도 삭제
        sync();
        assertThat(chatRoomRepository.existsById(dm)).isFalse();
    }

    @Test
    @DisplayName("단체방에서 모두 나가고 방장이 넘어간다. 혼자 있던 방은 삭제 (순서와 상관없이 방장이 저장됨)")
    void leavesGroups() {
        Long shared = chatRoomService.create(RoomCreateRequest.publicRoom("같이"), "alice").room().id();
        chatRoomService.join(shared, "bobby");
        Long alone = chatRoomService.create(new RoomCreateRequest("혼자"), "alice").room().id();
        Long shared2 = chatRoomService.create(RoomCreateRequest.publicRoom("같이2"), "alice").room().id();
        chatRoomService.join(shared2, "bobby");
        chatMessageService.send("alice", new ChatSendRequest(shared, "안녕"));

        var result = withdrawalService.withdraw("alice", "password123");
        sync();

        assertThat(result.leftRooms()).hasSize(3);
        assertThat(chatRoomRepository.existsById(alone)).isFalse();
        assertThat(chatRoomRepository.findById(shared).orElseThrow().getOwner().getId()).isEqualTo(bobId);
        assertThat(chatRoomRepository.findById(shared2).orElseThrow().getOwner().getId()).isEqualTo(bobId);
        assertThat(chatRoomService.members(shared)).hasSize(1);
        assertThat(chatMessageService.findByRoom(shared)).singleElement()
                .satisfies(m -> assertThat(m.sender()).isEqualTo("탈퇴한 회원"));
    }

    @Test
    @DisplayName("비밀번호가 틀리거나 관리자면 400이고 아무것도 바뀌지 않는다")
    void rejected() throws Exception {
        mvc.perform(withdraw("alice", "wrong")).andExpect(status().isBadRequest());
        mvc.perform(withdraw("admin", "test-admin-pw")).andExpect(status().isBadRequest());
        assertThat(memberService.getMe("alice").id()).isEqualTo(aliceId);
        assertThat(friendService.areFriends(aliceId, bobId)).isTrue();

        mvc.perform(withdraw("alice", "password123")).andExpect(status().isNoContent());
        assertThat(memberRepository.findByUsername("alice")).isEmpty();
    }

    private org.springframework.test.web.servlet.RequestBuilder withdraw(String username, String password) {
        return post("/api/me/withdraw").with(user(username)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"" + password + "\"}");
    }
}
