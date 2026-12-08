package com.github.jrohatsch.kanban;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.Optional;
import java.util.Set;
import java.util.HashSet;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.github.jrohatsch.kanban.controller.Tasks;
import com.github.jrohatsch.kanban.dto.TaskWithoutId;
import com.github.jrohatsch.kanban.entity.Task;
import com.github.jrohatsch.kanban.repository.TaskRepository;
import com.github.jrohatsch.kanban.repository.TagRepository;
import com.github.jrohatsch.kanban.repository.StatusRepository;
import com.github.jrohatsch.kanban.service.SseBroadcastService;
import com.github.jrohatsch.kanban.service.TaskService;
import com.github.jrohatsch.kanban.service.impl.JpaTaskService;

class ResponsibleUsersTest {

    private void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    @Test
    void taskStoresOnlyUserIdsAndTrimsBlankIds() {
        Set<String> inputIds = new HashSet<>(Set.of(" user-1 ", "user-2", " "));
        inputIds.add(null);
        Task task = new Task("task-1", "Title", Set.of(), "Backlog", "Content", inputIds);

        assertThat(task.getResponsibleUsers()).containsExactlyInAnyOrder("user-1", "user-2");
    }

    @Test
    void patchUpdatesResponsibleUserIds() throws Exception {
        Task task = new Task("task-1", "Title", Set.of(), "Backlog", "Content",
                Set.of("old-user"));
        TaskService taskService = mock(TaskService.class);
        SseBroadcastService sseBroadcastService = mock(SseBroadcastService.class);
        Tasks controller = new Tasks();
        setField(controller, "taskService", taskService);
        setField(controller, "sseBroadcastService", sseBroadcastService);

        when(taskService.getTaskById("task-1")).thenReturn(Optional.of(task));

        TaskWithoutId input = new TaskWithoutId(Set.of(), "Title", "Backlog", "Content",
                Set.of("user-1", "user-2"));
        Task result = controller.updateTask("task-1", input);

        assertThat(result.getResponsibleUsers()).containsExactlyInAnyOrder("user-1", "user-2");
        verify(taskService).updateTask(task);
    }

    @Test
    void jpaCreateStoresResponsibleUserIds() throws Exception {
        TaskRepository taskRepository = mock(TaskRepository.class);
        JpaTaskService service = new JpaTaskService();
        setField(service, "taskRepository", taskRepository);
        setField(service, "tagRepository", mock(TagRepository.class));
        setField(service, "statusRepository", mock(StatusRepository.class));

        when(taskRepository.findById(any())).thenReturn(Optional.empty());
        when(taskRepository.save(any(Task.class))).thenAnswer(invocation -> invocation.getArgument(0));

        TaskWithoutId input = new TaskWithoutId(Set.of(), "Title", "Backlog", "Content",
                Set.of("user-1", "user-2"));
        Task result = service.createTask(input);

        assertThat(result.getResponsibleUsers()).containsExactlyInAnyOrder("user-1", "user-2");
        ArgumentCaptor<Task> captor = ArgumentCaptor.forClass(Task.class);
        verify(taskRepository).save(captor.capture());
        assertThat(captor.getValue().getResponsibleUsers()).containsExactlyInAnyOrder("user-1", "user-2");
    }
}
