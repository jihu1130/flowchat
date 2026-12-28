package io.github.jihu1130.flowchat.domain.message.controller;

import io.github.jihu1130.flowchat.domain.message.dto.MessageChangedEvent;
import io.github.jihu1130.flowchat.domain.message.dto.MessageEditRequest;
import io.github.jihu1130.flowchat.domain.message.dto.MessageResponse;
import io.github.jihu1130.flowchat.domain.message.entity.Attachment;
import io.github.jihu1130.flowchat.domain.message.service.AttachmentStorage;
import io.github.jihu1130.flowchat.domain.message.service.ChatMessageService;
import io.github.jihu1130.flowchat.domain.message.service.MessageBroadcaster;
import io.github.jihu1130.flowchat.domain.room.service.RoomAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api/rooms/{roomId}/messages")
@RequiredArgsConstructor
public class ChatMessageApiController {

    private final ChatMessageService chatMessageService;
    private final RoomAccessService roomAccessService;
    private final MessageBroadcaster messageBroadcaster;
    private final AttachmentStorage attachmentStorage;

    /**
     * 방의 메시지 한 페이지 (오래된 순).
     * - 처음 방에 들어갈 때: before 없이 → 최신 size개
     * - 위로 스크롤할 때:   before=지금 화면의 가장 오래된 메시지 id → 그보다 이전 size개
     * - 검색 결과로 이동할 때: around=그 메시지 id → 그 메시지와 앞뒤 (size/2개씩 정도)
     * - 중간에서 아래로 스크롤할 때: after=지금 화면의 가장 새 메시지 id → 그보다 새 size개
     * before/after/around 중 하나만. 받은 개수가 size(around는 size/2)보다 적으면 그 방향 끝에 닿았다는 뜻
     * 참여한 방만 조회 가능 (아니면 404/403)
     */
    @GetMapping
    public List<MessageResponse> list(@PathVariable("roomId") Long roomId,
                                      @RequestParam(name = "before", required = false) Long before,
                                      @RequestParam(name = "after", required = false) Long after,
                                      @RequestParam(name = "around", required = false) Long around,
                                      @RequestParam(name = "size", defaultValue = "" + ChatMessageService.DEFAULT_PAGE_SIZE) int size,
                                      @AuthenticationPrincipal UserDetails user) {
        String username = user == null ? null : user.getUsername();
        roomAccessService.requireAccess(roomId, username);
        int cursors = (before != null ? 1 : 0) + (after != null ? 1 : 0) + (around != null ? 1 : 0);
        if (cursors > 1) {
            throw new IllegalArgumentException("before, after, around 중 하나만 쓸 수 있습니다");
        }
        if (around != null) {
            return chatMessageService.findAround(roomId, around, size, username);
        }
        if (after != null) {
            return chatMessageService.findAfter(roomId, after, size, username);
        }
        return chatMessageService.findByRoom(roomId, before, size, username);
    }

    /**
     * 방 안 메시지 검색: 글 내용 또는 첨부 파일 이름에 query가 들어간 메시지 (대소문자 무시), 최신순.
     * 더 이전 결과는 before=받은 결과 중 가장 오래된 id. 결과를 누르면 list?around={id}로 그 자리를 보여 주면 됨
     */
    @GetMapping("/search")
    public List<MessageResponse> search(@PathVariable("roomId") Long roomId,
                                        @RequestParam(name = "query") String query,
                                        @RequestParam(name = "before", required = false) Long before,
                                        @RequestParam(name = "size", defaultValue = "20") int size,
                                        @AuthenticationPrincipal UserDetails user) {
        String username = user == null ? null : user.getUsername();
        roomAccessService.requireAccess(roomId, username);
        return chatMessageService.search(roomId, query, before, size, username);
    }

    /**
     * 파일/사진 보내기 (multipart: file 필수, content 선택 = 함께 보낼 글). 10MB 이하.
     * 저장 후 글 메시지와 똑같이 방 구독자에게 실시간 전달.
     */
    @PostMapping(value = "/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public MessageResponse sendAttachment(@PathVariable("roomId") Long roomId,
                                          @RequestParam("file") MultipartFile file,
                                          @RequestParam(name = "content", required = false) String content,
                                          @AuthenticationPrincipal UserDetails user) {
        String username = requireLogin(user);
        var room = roomAccessService.requireMember(roomId, username);
        MessageResponse saved = chatMessageService.sendAttachment(username, roomId, file, content);
        messageBroadcaster.created(room, saved);
        return saved;
    }

    /**
     * 첨부 파일 내려받기 — 방에 들어갈 수 있는 사람만 (남의 1:1 방 사진은 404).
     * 사진은 화면에 바로 표시(inline), 그 밖의 파일과 download=true면 다운로드(attachment).
     */
    @GetMapping("/{messageId}/attachment")
    public ResponseEntity<Resource> attachment(@PathVariable("roomId") Long roomId,
                                               @PathVariable("messageId") Long messageId,
                                               @RequestParam(name = "download", defaultValue = "false") boolean download,
                                               @AuthenticationPrincipal UserDetails user) {
        String username = requireLogin(user);
        roomAccessService.requireAccess(roomId, username);
        Attachment attachment = chatMessageService.findAttachment(username, roomId, messageId);
        Resource file = attachmentStorage.load(attachment.getStoredName());
        if (file == null) {
            throw new NoSuchElementException("첨부 파일이 없습니다");
        }
        boolean inline = attachment.isImage() && !download;
        ContentDisposition disposition = (inline ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(attachment.getOriginalName(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(inline ? MediaType.parseMediaType(attachment.getContentType()) : MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(attachment.getSize())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .cacheControl(CacheControl.maxAge(Duration.ofDays(7)).cachePrivate()) // 내용이 바뀌지 않는 파일
                .body(file);
    }

    /** 내 메시지 수정 → 방에 있는 사람들에게 MESSAGE_UPDATED */
    @PatchMapping("/{messageId}")
    public MessageResponse edit(@PathVariable("roomId") Long roomId, @PathVariable("messageId") Long messageId,
                                @RequestBody MessageEditRequest request,
                                @AuthenticationPrincipal UserDetails user) {
        String username = requireLogin(user);
        var room = roomAccessService.requireAccess(roomId, username);
        roomAccessService.requireNotBlocked(roomId, username);
        MessageResponse updated = chatMessageService.edit(username, roomId, messageId, request.content());
        messageBroadcaster.changed(room, MessageChangedEvent.updated(updated));
        return updated;
    }

    /** 모두에게서 삭제 (내 메시지, 관리자는 공개 방의 모든 메시지) → 방에 있는 사람들에게 MESSAGE_DELETED (화면에서 사라짐) */
    @DeleteMapping("/{messageId}")
    public MessageResponse delete(@PathVariable("roomId") Long roomId, @PathVariable("messageId") Long messageId,
                                  @AuthenticationPrincipal UserDetails user) {
        String username = requireLogin(user);
        var room = roomAccessService.requireAccess(roomId, username);
        MessageResponse deleted = chatMessageService.delete(username, roomId, messageId);
        messageBroadcaster.changed(room, MessageChangedEvent.deleted(deleted));
        return deleted;
    }

    /**
     * 나에게서 삭제: 내 화면에서만 숨김 (남의 메시지도 가능). 다른 사람에게 알리지 않음 → 204.
     * 숨긴 메시지는 다음부터 목록·안 읽은 수에서 빠짐
     */
    @DeleteMapping("/{messageId}/for-me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void hideForMe(@PathVariable("roomId") Long roomId, @PathVariable("messageId") Long messageId,
                          @AuthenticationPrincipal UserDetails user) {
        String username = requireLogin(user);
        roomAccessService.requireAccess(roomId, username);
        chatMessageService.hideForMe(username, roomId, messageId);
        messageBroadcaster.hiddenForMe(roomId, messageId, username);
    }

    private String requireLogin(UserDetails user) {
        if (user == null) {
            throw new AccessDeniedException("로그인이 필요합니다");
        }
        return user.getUsername();
    }
}
