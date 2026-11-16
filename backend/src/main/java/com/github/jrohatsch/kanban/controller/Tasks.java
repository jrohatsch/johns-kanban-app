package com.github.jrohatsch.kanban.controller;

import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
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

import com.github.jrohatsch.kanban.dto.TaskWithoutId;
import com.github.jrohatsch.kanban.entity.Task;
import com.github.jrohatsch.kanban.service.TaskService;

@Controller
@RequestMapping("/api/tasks")
public class Tasks {
    private static final Logger logger = LoggerFactory.getLogger(Tasks.class);

    @Autowired
    TaskService taskService;

    @GetMapping("")
    public @ResponseBody Page<Task> getTasks(
            @RequestParam(required = false) String title,
            @RequestParam(required = false) String content,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) List<String> tags,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return taskService.getTasks(title, content, status, tags, page, size);
    }

    @GetMapping("/{id}")
    public @ResponseBody Task getTaskById(@PathVariable String id) {
        return taskService.getTaskById(id).orElse(null);
    }   

    @PostMapping("/create")
    public @ResponseBody Task createTask(@RequestBody TaskWithoutId task) {
        var createdTask = taskService.createTask(task);
        logger.info("Creating task with id: {}", createdTask.getId());
        return createdTask;
    }

    @PatchMapping("/{id}")
    public @ResponseBody Task updateTask(@PathVariable String id, @RequestBody TaskWithoutId updatedTask) {
        var optTask = taskService.getTaskById(id);

        if (optTask.isPresent()) {
            var task = optTask.get();

            // update every changed field besides id if needed
            if (!Objects.equals(updatedTask.title(), task.getTitle())) {
                logger.info("");
                task.setTitle(updatedTask.title());
            }

            if (!Objects.equals(updatedTask.status(), task.getStatus())) {
                task.setStatus(updatedTask.status());
            }

            if (!Objects.equals(updatedTask.tags(), task.getTags())) {
                task.setTags(taskService.resolveTags(updatedTask.tags()));
            }

            if (!Objects.equals(updatedTask.content(), task.getContent())) {
                task.setContent(updatedTask.content());
            }

            return taskService.updateTask(task);
        } else {
            // replace with proper error code 
            return null;
        }
    }

    @DeleteMapping("/{id}")
    public void deleteTask(@PathVariable String id) {
        taskService.deleteTaskById(id);
    } 
}
