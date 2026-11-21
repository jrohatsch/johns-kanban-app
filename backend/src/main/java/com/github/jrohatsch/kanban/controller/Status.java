package com.github.jrohatsch.kanban.controller;

import java.util.List;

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

import com.github.jrohatsch.kanban.dto.StatusRename;
import com.github.jrohatsch.kanban.service.TaskService;
import com.github.jrohatsch.kanban.service.SseBroadcastService;

@Controller
@RequestMapping("/api/status")
public class Status {
    private static final Logger logger = LoggerFactory.getLogger(Status.class);

    @Autowired
    TaskService taskService;

    @Autowired
    SseBroadcastService sseBroadcastService;

    @GetMapping("")
    public @ResponseBody Page<String> getStatuses(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        logger.info("GET /api/status requested: page={}, size={}", page, size);
        return taskService.getStatuses();
    }

    @PostMapping("/create")
    public @ResponseBody String createStatus(@RequestBody String status) {
        logger.info("POST /api/status/create requested: status={}", status);
        String normalizedStatus = status == null ? "" : status.trim();
        if (normalizedStatus.length() >= 2
                && normalizedStatus.startsWith("\"")
                && normalizedStatus.endsWith("\"")) {
            normalizedStatus = normalizedStatus.substring(1, normalizedStatus.length() - 1);
        }
        taskService.createStatus(normalizedStatus);
        sseBroadcastService.notifyBackendUpdated();
        return normalizedStatus;
    }

    @PatchMapping("/{status}/index")
    public @ResponseBody Page<String> setStatusIndex(@PathVariable String status,
            @RequestParam(defaultValue = "0") int index) {
        logger.info("PATCH /api/status/{}/index requested: index={}", status, index);
        taskService.setStatusIndex(status, index);
        sseBroadcastService.notifyBackendUpdated();
        return taskService.getStatuses();
    }

    @PatchMapping("/order")
    public @ResponseBody Page<String> reorderStatuses(@RequestBody List<String> orderedStatuses) {
        logger.info("PATCH /api/status/order requested: orderedStatuses={}", orderedStatuses);
        taskService.reorderStatuses(orderedStatuses);
        sseBroadcastService.notifyBackendUpdated();
        return taskService.getStatuses();
    }

    @PatchMapping("/rename")
    public @ResponseBody List<String> renameStatuses(@RequestBody List<StatusRename> statusRenames) {
        logger.info("PATCH /api/status/rename requested: statusRenames={}", statusRenames);
        List<String> renamedStatuses = taskService.renameStatuses(statusRenames);
        sseBroadcastService.notifyBackendUpdated();
        return renamedStatuses;
    }

    @DeleteMapping("/{status}")
    public void deleteStatus(@PathVariable String status) {
        logger.info("DELETE /api/status/{} requested", status);
        taskService.deleteStatus(status);
        sseBroadcastService.notifyBackendUpdated();
    }
}
