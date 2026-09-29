package com.github.jrohatsch.kanban.controller;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import com.github.jrohatsch.kanban.dto.*;
import com.github.jrohatsch.kanban.service.TaskService;

import io.swagger.v3.oas.annotations.parameters.RequestBody;


@Controller 
@RequestMapping("tasks") 
public class Tasks {
    @Autowired
    TaskService taskService;

    @GetMapping("")
    public @ResponseBody List<Task> getTasks() {
        return taskService.getTasks();
    }

    @GetMapping("/{id}")
    public @ResponseBody Task getTaskById(@PathVariable String id) {
        return taskService.getTaskById(id).orElse(null);
    }   

    @PostMapping("/create")
    public @ResponseBody Task createTask(@RequestBody TaskWithoutId task) {
        return taskService.createTask(task);
    }
}
