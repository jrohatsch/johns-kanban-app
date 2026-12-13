package com.github.jrohatsch.kanban.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.github.jrohatsch.kanban.entity.TaskHistoryEntry;

@Repository
public interface TaskHistoryRepository extends JpaRepository<TaskHistoryEntry, String> {

    /** Newest change first. Works for deleted tasks too (no FK to task). */
    List<TaskHistoryEntry> findByTaskIdOrderByCreatedAtDesc(String taskId);

    boolean existsByTaskId(String taskId);
}
