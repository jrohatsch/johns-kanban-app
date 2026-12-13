package com.github.jrohatsch.kanban.service.impl;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

import com.github.jrohatsch.kanban.entity.Attachment;
import com.github.jrohatsch.kanban.entity.Task;
import com.github.jrohatsch.kanban.entity.TaskFieldChange;
import com.github.jrohatsch.kanban.entity.TaskHistoryAction;
import com.github.jrohatsch.kanban.entity.TaskHistoryEntry;
import com.github.jrohatsch.kanban.repository.TaskHistoryRepository;
import com.github.jrohatsch.kanban.service.TaskHistoryService;

@Component
public class JpaTaskHistoryService implements TaskHistoryService {

    @Autowired
    TaskHistoryRepository taskHistoryRepository;

    @Override
    public TaskSnapshot snapshot(Task task) {
        if (task == null) {
            return new TaskSnapshot(null, null, null, null, null);
        }
        return new TaskSnapshot(
                task.getTitle(),
                task.getStatus(),
                task.getContent(),
                renderSet(task.getTags()),
                renderSet(task.getResponsibleUsers()));
    }

    @Override
    public void recordCreated(Task task) {
        TaskSnapshot after = snapshot(task);
        save(task.getId(), TaskHistoryAction.CREATED, creationChanges(after));
    }

    @Override
    public void recordUpdated(TaskSnapshot before, Task after) {
        if (before == null || after == null) {
            return;
        }
        TaskSnapshot now = snapshot(after);
        List<TaskFieldChange> changes = new ArrayList<>();
        addIfChanged(changes, "title", before.title(), now.title());
        addIfChanged(changes, "status", before.status(), now.status());
        addIfChanged(changes, "content", before.content(), now.content());
        addIfChanged(changes, "tags", before.tags(), now.tags());
        addIfChanged(changes, "responsibleUsers", before.responsibleUsers(), now.responsibleUsers());
        if (!changes.isEmpty()) {
            save(after.getId(), TaskHistoryAction.UPDATED, changes);
        }
    }

    @Override
    public void recordDeleted(String taskId, TaskSnapshot before) {
        List<TaskFieldChange> changes = new ArrayList<>();
        if (before != null) {
            addIfPresent(changes, "title", before.title());
            addIfPresent(changes, "status", before.status());
            addIfPresent(changes, "content", before.content());
            addIfPresent(changes, "tags", before.tags());
            addIfPresent(changes, "responsibleUsers", before.responsibleUsers());
        }
        save(taskId, TaskHistoryAction.DELETED, changes);
    }

    @Override
    public void recordFieldChange(String taskId, String field, String oldValue, String newValue) {
        if (Objects.equals(oldValue, newValue)) {
            return;
        }
        save(taskId, TaskHistoryAction.UPDATED, List.of(new TaskFieldChange(field, oldValue, newValue)));
    }

    @Override
    public void recordAttachmentAdded(String taskId, Attachment attachment) {
        save(taskId, TaskHistoryAction.ATTACHMENT_ADDED,
                List.of(new TaskFieldChange("attachment", null, attachment.getOriginalFilename())));
    }

    @Override
    public void recordAttachmentDeleted(String taskId, Attachment attachment) {
        save(taskId, TaskHistoryAction.ATTACHMENT_DELETED,
                List.of(new TaskFieldChange("attachment", attachment.getOriginalFilename(), null)));
    }

    @Override
    public List<TaskHistoryEntry> getHistoryForTask(String taskId) {
        return taskHistoryRepository.findByTaskIdOrderByCreatedAtDesc(taskId);
    }

    private void save(String taskId, TaskHistoryAction action, List<TaskFieldChange> changes) {
        taskHistoryRepository.save(new TaskHistoryEntry(
                UUID.randomUUID().toString(),
                taskId,
                action,
                currentActor(),
                Instant.now(),
                changes));
    }

    private List<TaskFieldChange> creationChanges(TaskSnapshot after) {
        List<TaskFieldChange> changes = new ArrayList<>();
        addInitialValue(changes, "title", after.title());
        addInitialValue(changes, "status", after.status());
        addInitialValue(changes, "content", after.content());
        addInitialValue(changes, "tags", after.tags());
        addInitialValue(changes, "responsibleUsers", after.responsibleUsers());
        return changes;
    }

    private void addInitialValue(List<TaskFieldChange> changes, String field, String value) {
        if (value != null) {
            changes.add(new TaskFieldChange(field, null, value));
        }
    }

    private void addIfChanged(List<TaskFieldChange> changes, String field, String oldValue, String newValue) {
        if (!Objects.equals(oldValue, newValue)) {
            changes.add(new TaskFieldChange(field, oldValue, newValue));
        }
    }

    private void addIfPresent(List<TaskFieldChange> changes, String field, String value) {
        if (value != null) {
            changes.add(new TaskFieldChange(field, value, null));
        }
    }

    /** Sorted, comma-joined rendering so set order never produces phantom diffs; null when empty. */
    private String renderSet(Set<String> values) {
        if (values == null || values.isEmpty()) {
            return null;
        }
        return values.stream()
                .filter(Objects::nonNull)
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .reduce((a, b) -> a + ", " + b)
                .orElse(null);
    }

    /** JWT subject of the authenticated user, or null when there is no (non-anonymous) authentication. */
    static String currentActor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || authentication instanceof AnonymousAuthenticationToken) {
            return null;
        }
        // A Jwt principal only exists after successful token validation by the
        // resource-server filter chain, so accept it even if this token type
        // does not flip isAuthenticated() to true.
        if (authentication.getPrincipal() instanceof Jwt jwt) {
            return jwt.getSubject();
        }
        if (!authentication.isAuthenticated()) {
            return null;
        }
        String name = authentication.getName();
        return name == null || name.isBlank() ? null : name;
    }
}
