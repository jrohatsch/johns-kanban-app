package com.github.jrohatsch.kanban.dto;

import java.time.Instant;
import java.util.List;

import com.github.jrohatsch.kanban.entity.TaskFieldChange;
import com.github.jrohatsch.kanban.entity.TaskHistoryAction;
import com.github.jrohatsch.kanban.entity.TaskHistoryEntry;

public record TaskHistoryResponse(
        String id,
        String taskId,
        TaskHistoryAction action,
        String actor,
        Instant createdAt,
        List<TaskFieldChangeResponse> changes) {

    public static TaskHistoryResponse from(TaskHistoryEntry entry) {
        return new TaskHistoryResponse(
                entry.getId(),
                entry.getTaskId(),
                entry.getAction(),
                entry.getActor(),
                entry.getCreatedAt(),
                entry.getChanges() == null ? List.of()
                        : entry.getChanges().stream().map(TaskFieldChangeResponse::from).toList());
    }

    /** One field-level diff; a null old/new value means the field was unset on that side. */
    public record TaskFieldChangeResponse(String field, String oldValue, String newValue) {
        public static TaskFieldChangeResponse from(TaskFieldChange change) {
            return new TaskFieldChangeResponse(change.getField(), change.getOldValue(), change.getNewValue());
        }
    }
}
