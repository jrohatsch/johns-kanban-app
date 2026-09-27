package com.github.jrohatsch.kanban.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import com.github.jrohatsch.kanban.dto.*;
import com.github.jrohatsch.kanban.service.TaskService;


@Controller 
@RequestMapping("tasks") 
public class Tasks {
    @Autowired
    TaskService taskService;

    public @ResponseBody Task getTaskById(@PathVariable String id) {
        return taskService.getTaskById(id);
    }   
}
