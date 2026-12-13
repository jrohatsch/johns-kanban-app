package com.github.jrohatsch.kanban.service;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.data.domain.Page;

import com.github.jrohatsch.kanban.dto.StatusRename;
import com.github.jrohatsch.kanban.dto.TaskWithoutId;
import com.github.jrohatsch.kanban.entity.Tag;
import com.github.jrohatsch.kanban.entity.Task;

public interface TaskService {

    public Task createTask(TaskWithoutId task);

    /** Duplicates a task (fields, tags, responsible users and attachments) under a new id. */
    public Task copyTask(String id);

    public Optional<Task> getTaskById(String id);

    public Task updateTask(Task task);

    public void deleteTaskById(String id);

    public Page<Task> getTasks(String title, String content, String status, List<String> tags, List<String> responsibleUsers, int page, int size);

    public Page<String> getTags();

    public Page<String> getStatuses();

    public String createStatus(String status);

    public void setStatusIndex(String status, int index);

    public void reorderStatuses(List<String> orderedStatuses);

    public List<String> renameStatuses(List<StatusRename> statusRenames);

    public void deleteStatus(String status);

    public Set<Tag> resolveTags(Set<String> tagNames);
}

