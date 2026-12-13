package com.github.jrohatsch.kanban.controller;

import java.util.List;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.server.ResponseStatusException;

import com.github.jrohatsch.kanban.dto.TaskHistoryResponse;
import com.github.jrohatsch.kanban.dto.TaskWithoutId;
import com.github.jrohatsch.kanban.entity.Task;
import com.github.jrohatsch.kanban.service.TaskHistoryService;
import com.github.jrohatsch.kanban.service.TaskService;
import com.github.jrohatsch.kanban.service.SseBroadcastService;

@Controller
@RequestMapping("/api/tasks")
public class Tasks {
    private static final Logger logger = LoggerFactory.getLogger(Tasks.class);

    @Autowired
    TaskService taskService;

    @Autowired
    SseBroadcastService sseBroadcastService;

    @Autowired(required = false)
    TaskHistoryService taskHistoryService;

    private void notifyTasksUpdated() {
        sseBroadcastService.notifyBackendUpdated();
    }

    @GetMapping("")
    public @ResponseBody Page<Task> getTasks(
            @RequestParam(required = false) String title,
            @RequestParam(required = false) String content,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) List<String> tags,
            @RequestParam(required = false) List<String> responsibleUsers,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        logger.info("GET /api/tasks requested: title={}, content={}, status={}, tags={}, responsibleUsers={}, page={}, size={}",
                title, content, status, tags, responsibleUsers, page, size);
        return taskService.getTasks(title, content, status, tags, responsibleUsers, page, size);
    }

    @GetMapping("/{id}")
    public @ResponseBody Task getTaskById(@PathVariable String id) {
        logger.info("GET /api/tasks/{} requested", id);
        return taskService.getTaskById(id).orElse(null);
    }

    @PostMapping("/create")
    public @ResponseBody Task createTask(@RequestBody TaskWithoutId task) {
        logger.info("POST /api/tasks/create requested: task={}", task);
        var createdTask = taskService.createTask(task);
        logger.info("Created task with id: {}", createdTask.getId());
        notifyTasksUpdated();
        return createdTask;
    }

    @PostMapping("/{id}/copy")
    public @ResponseBody Task copyTask(@PathVariable String id) {
        logger.info("POST /api/tasks/{}/copy requested", id);
        var copiedTask = taskService.copyTask(id);
        logger.info("Copied task {} to {}", id, copiedTask.getId());
        notifyTasksUpdated();
        return copiedTask;
    }

    @PatchMapping("/{id}")
    public @ResponseBody Task updateTask(@PathVariable String id, @RequestBody TaskWithoutId updatedTask) {
        logger.info("PATCH /api/tasks/{} requested: updatedTask={}", id, updatedTask);
        var optTask = taskService.getTaskById(id);

        if (optTask.isPresent()) {
            var task = optTask.get();

            // update every changed field besides id if needed
            if (!Objects.equals(updatedTask.title(), task.getTitle())) {
                logger.info("Updating task {} title from '{}' to '{}'", id, task.getTitle(), updatedTask.title());
                task.setTitle(updatedTask.title());
            }

            if (!Objects.equals(updatedTask.status(), task.getStatus())) {
                logger.info("Updating task {} status from '{}' to '{}'", id, task.getStatus(), updatedTask.status());
                task.setStatus(updatedTask.status());
            }

            if (!Objects.equals(updatedTask.tags(), task.getTags())) {
                logger.info("Updating task {} tags from '{}' to '{}'", id, task.getTags(), updatedTask.tags());
                task.setTags(taskService.resolveTags(updatedTask.tags()));
            }

            if (!Objects.equals(updatedTask.content(), task.getContent())) {
                logger.info("Updating task {} content", id);
                task.setContent(updatedTask.content());
            }

            if (!Objects.equals(updatedTask.responsibleUsers(), task.getResponsibleUsers())) {
                logger.info("Updating task {} responsible users", id);
                task.setResponsibleUsers(updatedTask.responsibleUsers());
            }

            taskService.updateTask(task);
            notifyTasksUpdated();
            return task;
        } else {
            logger.warn("PATCH /api/tasks/{} requested but task was not found", id);
            return null;
        }
    }

    /**
     * Change history of a task, newest first. History is retained after the
     * task is deleted; an id that never existed (and is not a deleted task)
     * yields 404, an existing task recorded before tracking began yields [].
     */
    @GetMapping("/{id}/history")
    public @ResponseBody List<TaskHistoryResponse> getTaskHistory(@PathVariable String id) {
        logger.info("GET /api/tasks/{}/history requested", id);
        if (taskHistoryService == null) {
            return List.of();
        }
        var history = taskHistoryService.getHistoryForTask(id);
        var task = taskService.getTaskById(id);
        if ((history == null || history.isEmpty()) && (task == null || task.isEmpty())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found");
        }
        return history == null ? List.of()
                : history.stream().map(TaskHistoryResponse::from).toList();
    }

    @DeleteMapping("/{id}")
    public void deleteTask(@PathVariable String id) {
        logger.info("DELETE /api/tasks/{} requested", id);
        taskService.deleteTaskById(id);
        notifyTasksUpdated();
    }

    @GetMapping(value = "stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @ResponseBody
    public SseEmitter stream() {
        return sseBroadcastService.subscribe();
    }
}
