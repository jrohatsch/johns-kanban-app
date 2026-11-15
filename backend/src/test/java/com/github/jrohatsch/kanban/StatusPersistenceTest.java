package com.github.jrohatsch.kanban;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.github.jrohatsch.kanban.dto.StatusRename;
import com.github.jrohatsch.kanban.service.TaskService;

@SpringBootTest
class StatusPersistenceTest {

    @Autowired
    private TaskService taskService;

    @BeforeEach
    void resetStatuses() {
        List<String> statuses = taskService.getStatuses().getContent();
        for (String status : statuses) {
            taskService.deleteStatus(status);
        }
        taskService.getStatuses();
    }

    @Test
    void createStatusPersistsInDatabase() {
        String status = taskService.createStatus("QA");

        assertThat(status).isEqualTo("QA");
        assertThat(taskService.getStatuses().getContent()).contains("QA");
    }

    @Test
    void setStatusIndexChangesStatusOrder() {
        taskService.createStatus("QA");
        taskService.createStatus("Blocked");

        taskService.setStatusIndex("Blocked", 0);

        assertThat(taskService.getStatuses().getContent()).containsSubsequence("Blocked", "Backlog", "InProgress", "Done", "QA");
    }

    @Test
    void renameStatusesUpdatesStatusNamesAndOrdering() {
        taskService.createStatus("Todo");
        taskService.createStatus("Doing");

        List<String> renamedStatuses = taskService.renameStatuses(List.of(
                new StatusRename("Todo", "To Do"),
                new StatusRename("Doing", "In Progress")));

        assertThat(renamedStatuses).containsExactly("To Do", "In Progress");
        assertThat(taskService.getStatuses().getContent()).contains("To Do", "In Progress");
    }
}
