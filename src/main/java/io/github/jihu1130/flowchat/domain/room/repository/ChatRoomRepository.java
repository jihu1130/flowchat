package io.github.jihu1130.flowchat.domain.room.repository;

import io.github.jihu1130.flowchat.domain.room.entity.ChatRoom;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ChatRoomRepository extends JpaRepository<ChatRoom, Long> {

    List<ChatRoom> findAllByOrderByCreatedAtDesc();
}