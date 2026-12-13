package com.github.jrohatsch.kanban;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import com.github.jrohatsch.kanban.controller.Tasks;
import com.github.jrohatsch.kanban.entity.Attachment;
import com.github.jrohatsch.kanban.entity.Tag;
import com.github.jrohatsch.kanban.entity.Task;
import com.github.jrohatsch.kanban.repository.AttachmentRepository;
import com.github.jrohatsch.kanban.repository.StatusRepository;
import com.github.jrohatsch.kanban.repository.TagRepository;
import com.github.jrohatsch.kanban.repository.TaskRepository;
import com.github.jrohatsch.kanban.service.AttachmentService;
import com.github.jrohatsch.kanban.service.SseBroadcastService;
import com.github.jrohatsch.kanban.service.TaskHistoryService;
import com.github.jrohatsch.kanban.service.TaskService;
import com.github.jrohatsch.kanban.service.impl.JpaAttachmentService;
import com.github.jrohatsch.kanban.service.impl.JpaTaskService;

class TaskCopyTest {

    @TempDir
    Path tempDir;

    private void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    private Task sampleTask() {
        return new Task("task-1", "Title", Set.of(new Tag("tag-1", "urgent")),
                "Backlog", "# Content", Set.of("user-1", "user-2"));
    }

    @Test
    void copyDuplicatesFieldsUnderNewIdAndCopiesAttachments() throws Exception {
        TaskRepository tasks = mock(TaskRepository.class);
        TagRepository tags = mock(TagRepository.class);
        TaskHistoryService history = mock(TaskHistoryService.class);
        AttachmentService attachments = mock(AttachmentService.class);
        when(tasks.findById(any())).thenAnswer(invocation ->
                "task-1".equals(invocation.getArgument(0)) ? Optional.of(sampleTask()) : Optional.empty());
        when(tasks.save(any(Task.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(tags.findAllByNameIn(any())).thenReturn(List.of(new Tag("tag-1", "urgent")));
        when(tags.save(any(Tag.class))).thenAnswer(invocation -> invocation.getArgument(0));

        JpaTaskService service = new JpaTaskService();
        setField(service, "taskRepository", tasks);
        setField(service, "statusRepository", mock(StatusRepository.class));
        setField(service, "tagRepository", tags);
        setField(service, "taskHistoryService", history);
        setField(service, "attachmentService", attachments);

        Task copied = service.copyTask("task-1");

        assertThat(copied.getId()).isNotEqualTo("task-1").isNotBlank();
        assertThat(copied.getTitle()).isEqualTo("Title");
        assertThat(copied.getStatus()).isEqualTo("Backlog");
        assertThat(copied.getContent()).isEqualTo("# Content");
        assertThat(copied.getTags()).containsExactly("urgent");
        assertThat(copied.getResponsibleUsers()).containsExactlyInAnyOrder("user-1", "user-2");
        verify(attachments).copyAllForTask("task-1", copied.getId());
        verify(history).recordCreated(copied);
    }

    @Test
    void copyOfUnknownTaskReturns404() throws Exception {
        TaskRepository tasks = mock(TaskRepository.class);
        when(tasks.findById(any())).thenReturn(Optional.empty());

        JpaTaskService service = new JpaTaskService();
        setField(service, "taskRepository", tasks);
        setField(service, "statusRepository", mock(StatusRepository.class));
        setField(service, "tagRepository", mock(TagRepository.class));

        assertThatThrownBy(() -> service.copyTask("missing"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void copyAttachmentsCopiesFilesAndMetadataToTargetTask() throws Exception {
        AttachmentRepository attachments = mock(AttachmentRepository.class);
        TaskRepository tasks = mock(TaskRepository.class);
        TaskHistoryService history = mock(TaskHistoryService.class);
        Attachment source = new Attachment("att-1", "task-1", "report.pdf", "application/pdf",
                5L, "stored-original.pdf", "user-1", Instant.parse("2026-01-01T00:00:00Z"));
        when(attachments.findByTaskIdOrderByCreatedAtAsc("task-1")).thenReturn(List.of(source));
        when(attachments.save(any(Attachment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        JpaAttachmentService service = new JpaAttachmentService();
        setField(service, "attachmentRepository", attachments);
        setField(service, "taskRepository", tasks);
        setField(service, "taskHistoryService", history);
        setField(service, "uploadDir", tempDir.toString());
        Files.writeString(tempDir.resolve("stored-original.pdf"), "hello");

        service.copyAllForTask("task-1", "task-2");

        ArgumentCaptor<Attachment> captor = ArgumentCaptor.forClass(Attachment.class);
        verify(attachments).save(captor.capture());
        Attachment copy = captor.getValue();
        assertThat(copy.getId()).isNotEqualTo("att-1");
        assertThat(copy.getTaskId()).isEqualTo("task-2");
        assertThat(copy.getOriginalFilename()).isEqualTo("report.pdf");
        assertThat(copy.getStoredFilename()).isNotEqualTo("stored-original.pdf");
        assertThat(Files.readString(tempDir.resolve(copy.getStoredFilename()))).isEqualTo("hello");
        // original file untouched
        assertThat(Files.readString(tempDir.resolve("stored-original.pdf"))).isEqualTo("hello");
        verify(history).recordAttachmentAdded(eq("task-2"), eq(copy));
    }

    @Test
    void copyControllerEndpointReturnsCopyAndNotifies() throws Exception {
        TaskService taskService = mock(TaskService.class);
        SseBroadcastService sse = mock(SseBroadcastService.class);
        Task copied = sampleTask();
        copied.setId("task-2");
        when(taskService.copyTask("task-1")).thenReturn(copied);

        Tasks controller = new Tasks();
        setField(controller, "taskService", taskService);
        setField(controller, "sseBroadcastService", sse);

        Task result = controller.copyTask("task-1");

        assertThat(result.getId()).isEqualTo("task-2");
        verify(sse).notifyBackendUpdated();
    }

    @Test
    void deleteControllerEndpointStillDelegatesToService() throws Exception {
        TaskService taskService = mock(TaskService.class);
        SseBroadcastService sse = mock(SseBroadcastService.class);

        Tasks controller = new Tasks();
        setField(controller, "taskService", taskService);
        setField(controller, "sseBroadcastService", sse);

        controller.deleteTask("task-1");

        verify(taskService).deleteTaskById("task-1");
        verify(sse).notifyBackendUpdated();
    }
}
