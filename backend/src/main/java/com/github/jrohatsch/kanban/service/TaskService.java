package com.github.jrohatsch.kanban.service;

import java.util.List;

import com.github.jrohatsch.kanban.dto.Task;
import com.github.jrohatsch.kanban.dto.TaskWithoutId;

public interface TaskService {

    public Task createTask(TaskWithoutId task);

    public Task getTaskById(String id);

    public Task updateTask(Task task);

    public Task deleteTaskById(String id);

	public List<Task> getTasks();
    
} 
