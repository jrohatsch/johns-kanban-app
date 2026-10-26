package com.github.jrohatsch.kanban;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.github.jrohatsch.kanban.service.TaskService;

@SpringBootTest
class StatusPersistenceTest {

    @Autowired
    private TaskService taskService;

    @Test
    void createStatusPersistsInDatabase() {
        String status = taskService.createStatus("QA");

        assertThat(status).isEqualTo("QA");
        assertThat(taskService.getStatuses().getContent()).contains("QA");
    }
}
