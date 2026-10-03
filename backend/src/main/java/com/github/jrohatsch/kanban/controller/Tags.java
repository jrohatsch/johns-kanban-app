package com.github.jrohatsch.kanban.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import com.github.jrohatsch.kanban.service.TaskService;

@Controller
@RequestMapping("tags")
public class Tags {
    @Autowired
    TaskService taskService;

    @GetMapping("")
    public @ResponseBody Page<String> getTasks(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return taskService.getTags();
    }
}
