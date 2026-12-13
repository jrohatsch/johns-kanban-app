package com.github.jrohatsch.kanban.entity;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

/**
 * One recorded change to a task: who did it, when, and the field-level diff.
 *
 * <p>Deliberately has <b>no foreign key to {@code task}</b>: the history of a
 * deleted task must survive the task itself, otherwise {@code ON DELETE}
 * behaviour (cascade/restrict) would either erase or block the audit trail.
 * {@code taskId} is a plain indexed column and stays valid after deletion.
 */
@Entity
@Table(name = "task_history")
public class TaskHistoryEntry {

    @Id
    private String id;

    @Column(name = "task_id", nullable = false)
    private String taskId;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false)
    private TaskHistoryAction action;

    /** JWT subject (Keycloak user id) that caused the change; null for system/internal changes. */
    @Column(name = "actor")
    private String actor;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "task_history_change", joinColumns = @JoinColumn(name = "task_history_id"))
    @OrderColumn(name = "change_index")
    private List<TaskFieldChange> changes = new ArrayList<>();

    protected TaskHistoryEntry() {
    }

    public TaskHistoryEntry(String id, String taskId, TaskHistoryAction action, String actor,
            Instant createdAt, List<TaskFieldChange> changes) {
        this.id = id;
        this.taskId = taskId;
        this.action = action;
        this.actor = actor;
        this.createdAt = createdAt;
        this.changes = changes == null ? new ArrayList<>() : new ArrayList<>(changes);
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getTaskId() { return taskId; }
    public void setTaskId(String taskId) { this.taskId = taskId; }
    public TaskHistoryAction getAction() { return action; }
    public void setAction(TaskHistoryAction action) { this.action = action; }
    public String getActor() { return actor; }
    public void setActor(String actor) { this.actor = actor; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public List<TaskFieldChange> getChanges() { return changes; }
    public void setChanges(List<TaskFieldChange> changes) {
        this.changes = changes == null ? new ArrayList<>() : new ArrayList<>(changes);
    }
}
