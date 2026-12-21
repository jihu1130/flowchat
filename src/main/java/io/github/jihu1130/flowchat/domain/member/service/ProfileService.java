package io.github.jihu1130.flowchat.domain.member.service;

import io.github.jihu1130.flowchat.domain.member.dto.MeResponse;
import io.github.jihu1130.flowchat.domain.member.dto.PasswordChangeRequest;
import io.github.jihu1130.flowchat.domain.member.dto.ProfileUpdateRequest;
import io.github.jihu1130.flowchat.domain.member.entity.Member;
import io.github.jihu1130.flowchat.domain.member.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.NoSuchElementException;

@Service
@RequiredArgsConstructor
@Transactional
public class ProfileService {

    private final MemberRepository memberRepository;
    private final PasswordEncoder passwordEncoder;
    private final ProfileImageStorage imageStorage;

    /** 닉네임/상태 메시지 변경 (앞뒤 공백 제거, 빈 상태 메시지는 지움) */
    public MeResponse updateProfile(String username, ProfileUpdateRequest request) {
        Member member = find(username);
        String status = request.statusMessage() == null ? null : request.statusMessage().trim();
        member.updateProfile(request.nickname().trim(), status);
        return MeResponse.from(member);
    }

    /** 현재 비밀번호 확인 후 변경 */
    public void changePassword(String username, PasswordChangeRequest request) {
        Member member = find(username);
        if (!passwordEncoder.matches(request.currentPassword(), member.getPassword())) {
            throw new IllegalArgumentException("현재 비밀번호가 일치하지 않습니다");
        }
        if (request.currentPassword().equals(request.newPassword())) {
            throw new IllegalArgumentException("새 비밀번호가 현재 비밀번호와 같습니다");
        }
        member.changePassword(passwordEncoder.encode(request.newPassword()));
    }

    /** 프로필 사진 교체. 이전 사진 파일은 DB 반영이 끝난 뒤 삭제 */
    public MeResponse changeProfileImage(String username, MultipartFile file) {
        Member member = find(username);
        String saved = imageStorage.save(file);
        String old = member.getProfileImage();
        member.changeProfileImage(saved);
        afterCommit(() -> imageStorage.delete(old), () -> imageStorage.delete(saved));
        return MeResponse.from(member);
    }

    /** 프로필 사진 삭제 → 기본 아바타 */
    public MeResponse removeProfileImage(String username) {
        Member member = find(username);
        String old = member.getProfileImage();
        member.changeProfileImage(null);
        afterCommit(() -> imageStorage.delete(old), () -> { });
        return MeResponse.from(member);
    }

    /**
     * 트랜잭션이 성공하면 onCommit, 실패(롤백)하면 onRollback 실행.
     * → DB와 파일이 어긋나지 않게 (DB 저장 실패 시 새 파일 정리, 성공 시에만 예전 파일 삭제)
     */
    private void afterCommit(Runnable onCommit, Runnable onRollback) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            onCommit.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                (status == STATUS_COMMITTED ? onCommit : onRollback).run();
            }
        });
    }

    private Member find(String username) {
        return memberRepository.findByUsername(username)
                .orElseThrow(() -> new NoSuchElementException("회원을 찾을 수 없습니다: " + username));
    }
}
