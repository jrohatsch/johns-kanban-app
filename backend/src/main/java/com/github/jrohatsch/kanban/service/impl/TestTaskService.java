package com.github.jrohatsch.kanban.service.impl;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.github.jrohatsch.kanban.dto.StatusRename;
import com.github.jrohatsch.kanban.dto.TaskWithoutId;
import com.github.jrohatsch.kanban.entity.Tag;
import com.github.jrohatsch.kanban.entity.Task;
import com.github.jrohatsch.kanban.service.TaskService;


public class TestTaskService implements TaskService {

    @Override
    public Task createTask(TaskWithoutId task) {
        return new Task(UUID.randomUUID().toString(), task.title(), resolveTags(task.tags()), task.status(), task.content(), task.responsibleUsers());
    }

    @Override
    public Task copyTask(String id) {
        Task source = getTaskById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found"));
        return new Task(UUID.randomUUID().toString(), source.getTitle(), resolveTags(source.getTags()),
                source.getStatus(), source.getContent(), source.getResponsibleUsers());
    }

    @Override
    public Optional<Task> getTaskById(String id) {
        Set<String> tags = new HashSet<>();

        tags.add("tagA");
        tags.add("tagB");

        String content = """
                # Heading 1
                ## Heading 2
                * unordered list item 1
                * unordered list item 2
                
                normal text
                """;

        String status = "Backlog";
        String title = "Best Title";
        
        return Optional.of(new Task(id, title, resolveTags(tags), status, content));
    }

    @Override
    public Task updateTask(Task task) {
        throw new UnsupportedOperationException("Unimplemented method 'updateTask'");
    }

    @Override
    public void deleteTaskById(String id) {
        throw new UnsupportedOperationException("Unimplemented method 'deleteTaskById'");
    }

    public Page<Task> getTasks() {
        List<Task> output = new ArrayList<>();
        for (int i=0;i<20;++i) {
            output.add(getTaskById("testTask%d".formatted(i)).get());
        }

        return new PageImpl<>(output); 
    }

    @Override
    public Page<Task> getTasks(String title, String content, String status, List<String> tags, List<String> responsibleUsers, int page, int size) {
        return getTasks();
    }

    @Override
    public Page<String> getTags() {
        return new PageImpl<>(List.of("tagA", "tagB"));
    }

    @Override
    public Page<String> getStatuses() {
        return new PageImpl<>(List.of("Backlog", "InProgress", "Done"));
    }

    @Override
    public String createStatus(String status) {
        if (status == null) {
            return "";
        }

        String normalizedStatus = status.trim();
        return normalizedStatus.isEmpty() ? "" : normalizedStatus;
    }

    @Override
    public void setStatusIndex(String status, int index) {
        // no-op in the in-memory test implementation
    }

    @Override
    public void reorderStatuses(List<String> orderedStatuses) {
        // no-op in the in-memory test implementation
    }

    @Override
    public List<String> renameStatuses(List<StatusRename> statusRenames) {
        return statusRenames == null ? List.of() : statusRenames.stream()
                .filter(rename -> rename != null && rename.oldName() != null && rename.newName() != null)
                .map(rename -> rename.newName().trim())
                .filter(name -> !name.isEmpty())
                .toList();
    }

    @Override
    public void deleteStatus(String status) {
        // no-op in the in-memory test implementation
    }

    @Override
    public Set<Tag> resolveTags(Set<String> tagNames) {
        if (tagNames == null || tagNames.isEmpty()) {
            return new HashSet<>();
        }

        Set<Tag> resolvedTags = new HashSet<>();
        for (String tagName : tagNames) {
            if (tagName != null && !tagName.isBlank()) {
                resolvedTags.add(new Tag(UUID.randomUUID().toString(), tagName.trim()));
            }
        }

        return resolvedTags;
    }
}


