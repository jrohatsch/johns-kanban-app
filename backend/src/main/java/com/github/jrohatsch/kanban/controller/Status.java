package com.github.jrohatsch.kanban.controller;

import java.util.List;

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

import com.github.jrohatsch.kanban.dto.StatusRename;
import com.github.jrohatsch.kanban.service.TaskService;

@Controller
@RequestMapping("/api/status")
public class Status {
    @Autowired
    TaskService taskService;

    @GetMapping("")
    public @ResponseBody Page<String> getStatuses(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return taskService.getStatuses();
    }

    @PostMapping("/create")
    public @ResponseBody String createStatus(@RequestBody String status) {
        String normalizedStatus = status == null ? "" : status.trim();
        if (normalizedStatus.length() >= 2
                && normalizedStatus.startsWith("\"")
                && normalizedStatus.endsWith("\"")) {
            normalizedStatus = normalizedStatus.substring(1, normalizedStatus.length() - 1);
        }
        return taskService.createStatus(normalizedStatus);
    }

    @PatchMapping("/{status}/index")
    public @ResponseBody Page<String> setStatusIndex(@PathVariable String status,
            @RequestParam(defaultValue = "0") int index) {
        taskService.setStatusIndex(status, index);
        return taskService.getStatuses();
    }

    @PatchMapping("/order")
    public @ResponseBody Page<String> reorderStatuses(@RequestBody List<String> orderedStatuses) {
        taskService.reorderStatuses(orderedStatuses);
        return taskService.getStatuses();
    }

    @PatchMapping("/rename")
    public @ResponseBody List<String> renameStatuses(@RequestBody List<StatusRename> statusRenames) {
        return taskService.renameStatuses(statusRenames);
    }

    @DeleteMapping("/{status}")
    public void deleteStatus(@PathVariable String status) {
        taskService.deleteStatus(status);
    }
}
