package com.github.jrohatsch.kanban.service;

import java.util.List;

import com.github.jrohatsch.kanban.entity.Attachment;
import com.github.jrohatsch.kanban.entity.Task;
import com.github.jrohatsch.kanban.entity.TaskHistoryEntry;

/**
 * Records and reads the change history of tasks.
 *
 * <p>Recording happens in the service layer, in the same transaction as the
 * mutation itself, so a rolled-back task change leaves no history behind
 * (and vice versa). The actor is taken from the current security context
 * (JWT subject) unless a method is given an explicit one; it stays
 * {@code null} for system/internal changes without an authenticated user.
 */
public interface TaskHistoryService {

    /**
     * Immutable rendering of a task's trackable fields (tags and responsible
     * users as sorted, comma-joined names/ids, {@code null} when empty).
     * Capture this <em>before</em> saving an update: merging the updated task
     * into the JPA persistence context would otherwise overwrite the
     * previously loaded instance and make the diff empty.
     */
    record TaskSnapshot(String title, String status, String content, String tags, String responsibleUsers) {
    }

    TaskSnapshot snapshot(Task task);

    void recordCreated(Task task);

    /** Records an UPDATED entry diffing {@code before} against {@code after}; a no-op update records nothing. */
    void recordUpdated(TaskSnapshot before, Task after);

    void recordDeleted(String taskId, TaskSnapshot before);

    /** Records a single-field UPDATED entry (used for bulk status renames/removals that bypass updated entities). */
    void recordFieldChange(String taskId, String field, String oldValue, String newValue);

    void recordAttachmentAdded(String taskId, Attachment attachment);

    void recordAttachmentDeleted(String taskId, Attachment attachment);

    /** Newest change first; also returns the history of an already deleted task. */
    List<TaskHistoryEntry> getHistoryForTask(String taskId);
}
