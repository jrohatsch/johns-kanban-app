package com.github.jrohatsch.kanban;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;

import com.github.jrohatsch.kanban.controller.Status;
import com.github.jrohatsch.kanban.controller.Tags;
import com.github.jrohatsch.kanban.controller.Tasks;
import com.github.jrohatsch.kanban.dto.StatusRename;
import com.github.jrohatsch.kanban.dto.TaskWithoutId;
import com.github.jrohatsch.kanban.entity.Tag;
import com.github.jrohatsch.kanban.entity.Task;
import com.github.jrohatsch.kanban.repository.TagRepository;
import com.github.jrohatsch.kanban.service.SseBroadcastService;
import com.github.jrohatsch.kanban.service.TaskService;

class BackendMutationSseTest {

    private TaskService taskService;
    private SseBroadcastService sseBroadcastService;

    @BeforeEach
    void setUp() {
        taskService = mock(TaskService.class);
        sseBroadcastService = mock(SseBroadcastService.class);
    }

    private void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    @Test
    void taskCreateUpdateAndDeleteSendSseUpdates() throws Exception {
        Tasks controller = new Tasks();
        setField(controller, "taskService", taskService);
        setField(controller, "sseBroadcastService", sseBroadcastService);

        TaskWithoutId input = new TaskWithoutId(Set.of("urgent"), "Title", "Backlog", "Content");
        Task task = new Task("task-1", "Title", Set.of(), "Backlog", "Content");

        when(taskService.createTask(input)).thenReturn(task);
        when(taskService.getTaskById("task-1")).thenReturn(Optional.of(task));
        when(taskService.resolveTags(Set.of("urgent"))).thenReturn(Set.of());

        controller.createTask(input);
        controller.updateTask("task-1", input);
        controller.deleteTask("task-1");

        verify(sseBroadcastService, times(3)).notifyBackendUpdated();
    }

    @Test
    void statusMutationsSendSseUpdates() throws Exception {
        Status controller = new Status();
        setField(controller, "taskService", taskService);
        setField(controller, "sseBroadcastService", sseBroadcastService);

        when(taskService.getStatuses()).thenReturn(new PageImpl<>(List.of()));

        controller.createStatus("QA");
        controller.setStatusIndex("QA", 0);
        controller.reorderStatuses(List.of("Backlog", "QA"));
        controller.renameStatuses(List.of(new StatusRename("QA", "Testing")));
        controller.deleteStatus("Testing");

        verify(sseBroadcastService, times(5)).notifyBackendUpdated();
    }

    @Test
    void tagCreationSendsSseUpdate() throws Exception {
        Tags controller = new Tags();
        TagRepository tagRepository = mock(TagRepository.class);
        setField(controller, "tagRepository", tagRepository);
        setField(controller, "sseBroadcastService", sseBroadcastService);

        Tag tag = new Tag("tag-1", "urgent");
        when(tagRepository.findByName("urgent")).thenReturn(Optional.of(tag));

        controller.createTag(new Tag("ignored", "urgent"));

        verify(sseBroadcastService).notifyBackendUpdated();
    }
}
