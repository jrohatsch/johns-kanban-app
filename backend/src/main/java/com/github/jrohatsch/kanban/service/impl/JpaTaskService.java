package com.github.jrohatsch.kanban.service.impl;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.github.jrohatsch.kanban.dto.Task;
import com.github.jrohatsch.kanban.dto.TaskWithoutId;
import com.github.jrohatsch.kanban.repository.TaskRepository;
import com.github.jrohatsch.kanban.service.TaskService;

@Component 
public class JpaTaskService implements TaskService {
    @Autowired 
    TaskRepository taskRepository;

    @Override
    public Task createTask(TaskWithoutId task) {
        String newID = UUID.randomUUID().toString();

        // check if ID is not already taken
        while (taskRepository.findById(newID).isPresent()) {
            newID = UUID.randomUUID().toString();
        }

        return taskRepository.save(new Task(newID, task.title(), task.tags(), task.status(), task.content()));
    }

    @Override
    public Optional<Task> getTaskById(String id) {
        return taskRepository.findById(id);
    }

    @Override
    public Task updateTask(Task task) {
        return taskRepository.save(task);
    }

    @Override
    public void deleteTaskById(String id) {
        taskRepository.deleteById(id);
    }

    @Override
    public List<Task> getTasks() {
        return taskRepository.findAll();
    }
    
}
