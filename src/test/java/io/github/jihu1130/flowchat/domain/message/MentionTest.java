package io.github.jihu1130.flowchat.domain.message;

import io.github.jihu1130.flowchat.domain.friend.service.FriendService;
import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import io.github.jihu1130.flowchat.domain.message.dto.ChatSendRequest;
import io.github.jihu1130.flowchat.domain.message.dto.MessageCreatedEvent;
import io.github.jihu1130.flowchat.domain.message.dto.MessageResponse;
import io.github.jihu1130.flowchat.domain.message.dto.MessageResponse.MentionedMember;
import io.github.jihu1130.flowchat.domain.message.service.ChatMessageService;
import io.github.jihu1130.flowchat.domain.message.service.MentionParser;
import io.github.jihu1130.flowchat.domain.read.service.ReadStatusService;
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
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 멘션(@아이디): 찾기, 저장, 응답·알림, 안 읽은 멘션 수, 수정·삭제 */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MentionTest {

    @Autowired MockMvc mvc;
    @Autowired ChatMessageService chatMessageService;
    @Autowired ChatRoomService chatRoomService;
    @Autowired MemberService memberService;
    @Autowired FriendService friendService;
    @Autowired ReadStatusService readStatusService;

    Long roomId;
    Long bobId;

    @BeforeEach
    void setUp() {
        memberService.signup(new SignupRequest("alice", "앨리스", "password123"));
        memberService.signup(new SignupRequest("bob_kim", "밥", "password123"));
        memberService.signup(new SignupRequest("carol", "캐롤", "password123"));
        memberService.signup(new SignupRequest("outsider", "밖사람", "password123"));
        bobId = memberService.getMe("bob_kim").id();
        roomId = chatRoomService.create(RoomCreateRequest.publicRoom("방"), "alice").room().id();
        chatRoomService.join(roomId, "bob_kim");
        chatRoomService.join(roomId, "carol");
    }

    private MessageResponse send(String user, String text) {
        return chatMessageService.send(user, new ChatSendRequest(roomId, text));
    }

    @Test
    @DisplayName("찾기: @아이디만, 이메일은 아님, 문장 끝 마침표 제외, 대소문자 무시, 4자 미만 제외")
    void parser() {
        assertThat(MentionParser.usernames("@Bob_Kim 안녕, @carol. 그리고 a@b.com, @abc"))
                .containsExactly("bob_kim", "carol");
        assertThat(MentionParser.usernames("멘션 없음")).isEmpty();
        assertThat(MentionParser.usernames("@@carol @carol @carol")).containsExactly("carol");
    }

    @Test
    @DisplayName("보내기: 그 방 참여자만 멘션되고, 나 자신·참여자 아닌 사람·없는 아이디는 무시")
    void send_onlyParticipants() {
        MessageResponse m = send("alice", "@bob_kim @carol @alice @outsider @nobody 회의해요");

        assertThat(m.mentions()).extracting(MentionedMember::username).containsExactlyInAnyOrder("bob_kim", "carol");
        assertThat(m.mentions()).extracting(MentionedMember::nickname).contains("밥");
        assertThat(MessageCreatedEvent.of(m).mentionedIds()).contains(bobId);
        // 목록으로 다시 불러와도 그대로
        assertThat(chatMessageService.findByRoom(roomId, null, 50, "bob_kim").get(0).mentions()).hasSize(2);
    }

    @Test
    @DisplayName("안 읽은 멘션 수: 나를 멘션한 안 읽은 메시지만 세고, 읽으면 0")
    void unreadMentionCounts() {
        send("alice", "@bob_kim 이거 봐 줘");
        send("alice", "그냥 말");
        MessageResponse last = send("carol", "@bob_kim @alice 둘 다");

        assertThat(readStatusService.unreadMentionCounts("bob_kim")).containsEntry(roomId, 2L);
        assertThat(readStatusService.unreadMentionCounts("alice")).containsEntry(roomId, 1L);
        assertThat(readStatusService.unreadMentionCounts("carol")).doesNotContainKey(roomId);
        assertThat(chatRoomService.findAll("bob_kim").get(0).mentionCount()).isEqualTo(2);

        readStatusService.markRead("bob_kim", roomId, last.id());
        assertThat(readStatusService.unreadMentionCounts("bob_kim")).doesNotContainKey(roomId);
    }

    @Test
    @DisplayName("수정하면 멘션을 다시 계산하고, 삭제하면 멘션도 사라진다 (안 읽은 멘션 수에서도 빠짐)")
    void editAndDelete() {
        MessageResponse m = send("alice", "@bob_kim 봐 줘");
        MessageResponse edited = chatMessageService.edit("alice", roomId, m.id(), "@carol 로 바꿀게");
        assertThat(edited.mentions()).extracting(MentionedMember::username).containsExactly("carol");
        assertThat(readStatusService.unreadMentionCounts("bob_kim")).doesNotContainKey(roomId);

        MessageResponse deleted = chatMessageService.delete("alice", roomId, m.id());
        assertThat(deleted.mentions()).isEmpty();
        assertThat(readStatusService.unreadMentionCounts("carol")).doesNotContainKey(roomId);
    }

    @Test
    @DisplayName("1:1 방에서는 상대를 멘션할 수 있고, 멘션이 있는 방도 삭제된다")
    void direct_and_roomDelete() {
        friendService.sendRequest("alice", "bob_kim");
        friendService.accept("bob_kim", friendService.requests("bob_kim").received().get(0).requestId());
        Long dm = chatRoomService.openDirect("alice", bobId).forMe().id();
        MessageResponse m = chatMessageService.send("alice", new ChatSendRequest(dm, "@bob_kim 안녕"));
        assertThat(m.mentions()).extracting(MentionedMember::id).containsExactly(bobId);

        send("alice", "@carol 단체방 멘션");
        chatRoomService.delete(roomId, "alice"); // message_mention이 메시지를 참조해도 삭제 실패하지 않음
    }

    @Test
    @DisplayName("API: 메시지에 mentions, 방 목록에 mentionCount, 수정 API도 멘션 반영")
    void api() throws Exception {
        MessageResponse m = send("alice", "@bob_kim 확인");

        mvc.perform(get("/api/rooms/" + roomId + "/messages").with(user("bob_kim")))
                .andExpect(jsonPath("$[0].mentions[0].username").value("bob_kim"));
        mvc.perform(get("/api/rooms").with(user("bob_kim")))
                .andExpect(jsonPath("$[0].mentionCount").value(1));
        mvc.perform(patch("/api/rooms/" + roomId + "/messages/" + m.id()).with(user("alice"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"@carol 확인\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mentions[0].username").value("carol"));
    }
}
