package com.github.jrohatsch.kanban;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import com.github.jrohatsch.kanban.entity.Tag;
import com.github.jrohatsch.kanban.entity.Task;
import com.github.jrohatsch.kanban.repository.TagRepository;
import com.github.jrohatsch.kanban.repository.TaskRepository;

@SpringBootTest
class TagRepositoryTest {

    @Autowired
    private TagRepository tagRepository;

    @Autowired
    private TaskRepository taskRepository;

    @Test
    void canPersistTagsIndependentlyFromTasks() {
        Tag urgent = tagRepository.save(new Tag(UUID.randomUUID().toString(), "urgent"));

        Task task = new Task(
                UUID.randomUUID().toString(),
                "Write docs",
                Set.of(urgent),
                "Backlog",
                "Need a tag entry before task creation");

        Task savedTask = taskRepository.save(task);

        assertThat(savedTask.getTags()).contains("urgent");
        assertThat(tagRepository.findByName("urgent")).isPresent();
        assertThat(taskRepository.findById(savedTask.getId())).isPresent();
    }
}
