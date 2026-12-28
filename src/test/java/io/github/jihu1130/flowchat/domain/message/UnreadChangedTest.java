package io.github.jihu1130.flowchat.domain.message;

import io.github.jihu1130.flowchat.domain.member.dto.SignupRequest;
import io.github.jihu1130.flowchat.domain.member.service.MemberService;
import io.github.jihu1130.flowchat.domain.message.dto.ChatSendRequest;
import io.github.jihu1130.flowchat.domain.message.dto.MessageResponse;
import io.github.jihu1130.flowchat.domain.message.service.ChatMessageService;
import io.github.jihu1130.flowchat.domain.read.dto.UnreadChangedEvent;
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
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 메시지 수정·삭제 → 아직 안 읽은 참여자에게 UNREAD_CHANGED (목록의 안 읽은 수·멘션 수) */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class UnreadChangedTest {

    private static final String QUEUE = "/queue/rooms";

    @Autowired MockMvc mvc;
    @Autowired ChatMessageService chatMessageService;
    @Autowired ChatRoomService chatRoomService;
    @Autowired MemberService memberService;
    @Autowired ReadStatusService readStatusService;
    @MockitoSpyBean SimpMessagingTemplate messagingTemplate;

    Long roomId;

    @BeforeEach
    void setUp() {
        memberService.signup(new SignupRequest("alice", "앨리스", "password123"));
        memberService.signup(new SignupRequest("bob_kim", "밥", "password123"));
        memberService.signup(new SignupRequest("carol", "캐롤", "password123"));
        memberService.signup(new SignupRequest("outsider", "밖사람", "password123"));
        roomId = chatRoomService.create(RoomCreateRequest.publicRoom("방"), "alice").room().id();
        chatRoomService.join(roomId, "bob_kim");
        chatRoomService.join(roomId, "carol");
    }

    private MessageResponse send(String text) {
        return chatMessageService.send("alice", new ChatSendRequest(roomId, text));
    }

    private void edit(MessageResponse m, String text) throws Exception {
        mvc.perform(patch("/api/rooms/" + roomId + "/messages/" + m.id()).with(user("alice"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"" + text + "\"}")).andExpect(status().isOk());
    }

    private void remove(MessageResponse m) throws Exception {
        mvc.perform(delete("/api/rooms/" + roomId + "/messages/" + m.id()).with(user("alice"))).andExpect(status().isOk());
    }

    private void verifySent(String username, long unread, long mentions) {
        verify(messagingTemplate).convertAndSendToUser(username, QUEUE, UnreadChangedEvent.of(roomId, unread, mentions));
    }

    private void verifyNotSent(String username) {
        verify(messagingTemplate, never()).convertAndSendToUser(eq(username), anyString(), any(UnreadChangedEvent.class));
    }

    @Test
    @DisplayName("수정으로 멘션이 옮겨 가면 각자의 멘션 수가 바뀌어 간다. 보낸 사람·참여하지 않은 사람에게는 안 감")
    void edit_movesMention() throws Exception {
        MessageResponse m = send("@bob_kim 봐 줘");
        send("다음 말");

        edit(m, "@carol 봐 줘");

        verifySent("bob_kim", 2, 0);
        verifySent("carol", 2, 1);
        verifyNotSent("alice");
        verifyNotSent("outsider");
    }

    @Test
    @DisplayName("삭제하면 안 읽은 수가 줄고, 마지막 하나였으면 0으로 간다")
    void delete_reducesUnread() throws Exception {
        MessageResponse m = send("@bob_kim 지울 말");

        remove(m);

        verifySent("bob_kim", 0, 0);
        verifySent("carol", 0, 0);
    }

    @Test
    @DisplayName("이미 읽은 사람에게는 알리지 않는다")
    void alreadyRead_notNotified() throws Exception {
        MessageResponse m = send("@bob_kim 안녕");
        readStatusService.markRead("bob_kim", roomId, m.id());

        edit(m, "@bob_kim 고침");

        verifyNotSent("bob_kim");
        verifySent("carol", 1, 0);
    }

    @Test
    @DisplayName("나에게서 삭제한 메시지가 수정되면 다시 세어진 수가 간다")
    void hiddenThenEdited_countedAgain() throws Exception {
        MessageResponse m = send("숨길 말");
        chatMessageService.hideForMe("bob_kim", roomId, m.id());

        edit(m, "@bob_kim 고친 말");

        verifySent("bob_kim", 1, 1);
    }
}
