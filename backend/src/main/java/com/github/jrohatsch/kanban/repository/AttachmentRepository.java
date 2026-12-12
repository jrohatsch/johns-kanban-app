package com.github.jrohatsch.kanban.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.github.jrohatsch.kanban.entity.Attachment;

@Repository
public interface AttachmentRepository extends JpaRepository<Attachment, String> {

    List<Attachment> findByTaskIdOrderByCreatedAtAsc(String taskId);

    Optional<Attachment> findByIdAndTaskId(String id, String taskId);

    void deleteByTaskId(String taskId);
}
