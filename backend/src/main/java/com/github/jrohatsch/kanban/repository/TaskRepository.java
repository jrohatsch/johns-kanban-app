package com.github.jrohatsch.kanban.repository;
import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.github.jrohatsch.kanban.entity.Task;

@Repository
public interface TaskRepository extends JpaRepository<Task, String>, JpaSpecificationExecutor<Task> {

    @Query(value = "SELECT DISTINCT tag FROM task_tags", nativeQuery = true)
    public List<String> findAllDistinctTags();

    @Query(value = "SELECT DISTINCT status FROM task WHERE status IS NOT NULL AND status <> ''", nativeQuery = true)
    public List<String> findAllDistinctStatuses();

    List<Task> findByStatus(String status);

    @Modifying
    @Query(value = "UPDATE task SET status = :newStatus WHERE status = :oldStatus", nativeQuery = true)
    public void updateStatusForTasks(@Param("oldStatus") String oldStatus, @Param("newStatus") String newStatus);
}
