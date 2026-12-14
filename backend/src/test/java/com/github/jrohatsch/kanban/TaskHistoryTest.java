package com.github.jrohatsch.kanban;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.server.ResponseStatusException;

import com.github.jrohatsch.kanban.controller.Tasks;
import com.github.jrohatsch.kanban.dto.TaskHistoryResponse;
import com.github.jrohatsch.kanban.dto.TaskWithoutId;
import com.github.jrohatsch.kanban.entity.Attachment;
import com.github.jrohatsch.kanban.entity.Tag;
import com.github.jrohatsch.kanban.entity.Task;
import com.github.jrohatsch.kanban.entity.TaskFieldChange;
import com.github.jrohatsch.kanban.entity.TaskHistoryAction;
import com.github.jrohatsch.kanban.entity.TaskHistoryEntry;
import com.github.jrohatsch.kanban.repository.AttachmentRepository;
import com.github.jrohatsch.kanban.repository.StatusRepository;
import com.github.jrohatsch.kanban.repository.TagRepository;
import com.github.jrohatsch.kanban.repository.TaskHistoryRepository;
import com.github.jrohatsch.kanban.repository.TaskRepository;
import com.github.jrohatsch.kanban.service.TaskHistoryService;
import com.github.jrohatsch.kanban.service.TaskService;
import com.github.jrohatsch.kanban.service.impl.JpaAttachmentService;
import com.github.jrohatsch.kanban.service.impl.JpaTaskHistoryService;
import com.github.jrohatsch.kanban.service.impl.JpaTaskService;

class TaskHistoryTest {

    @TempDir
    Path tempDir;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    private JpaTaskHistoryService recorder(TaskHistoryRepository repository) throws Exception {
        JpaTaskHistoryService service = new JpaTaskHistoryService();
        setField(service, "taskHistoryRepository", repository);
        return service;
    }

    private Task sampleTask() {
        return new Task("task-1", "Title", Set.of(new Tag("tag-1", "urgent")),
                "Backlog", "# Content", Set.of("user-2", "user-1"));
    }

    private TaskHistoryEntry capturedEntry(TaskHistoryRepository repository) {
        ArgumentCaptor<TaskHistoryEntry> captor = ArgumentCaptor.forClass(TaskHistoryEntry.class);
        verify(repository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void creationRecordsAllPopulatedFieldsAsInitialValues() throws Exception {
        TaskHistoryRepository repository = mock(TaskHistoryRepository.class);
        recorder(repository).recordCreated(sampleTask());

        TaskHistoryEntry entry = capturedEntry(repository);
        assertThat(entry.getTaskId()).isEqualTo("task-1");
        assertThat(entry.getAction()).isEqualTo(TaskHistoryAction.CREATED);
        assertThat(entry.getActor()).isNull();
        assertThat(entry.getCreatedAt()).isNotNull();
        assertThat(entry.getChanges()).extracting(TaskFieldChange::getField)
                .containsExactly("title", "status", "content", "tags", "responsibleUsers");
        assertThat(entry.getChanges()).allSatisfy(change -> assertThat(change.getOldValue()).isNull());
        assertThat(entry.getChanges().get(3).getNewValue()).isEqualTo("urgent");
        // set-valued fields are rendered sorted, regardless of input order
        assertThat(entry.getChanges().get(4).getNewValue()).isEqualTo("user-1, user-2");
    }

    @Test
    void updateRecordsOnlyChangedFields() throws Exception {
        TaskHistoryRepository repository = mock(TaskHistoryRepository.class);
        JpaTaskHistoryService service = recorder(repository);
        TaskHistoryService.TaskSnapshot before = service.snapshot(sampleTask());

        Task after = sampleTask();
        after.setTitle("New title");
        after.setTags(Set.of());
        service.recordUpdated(before, after);

        TaskHistoryEntry entry = capturedEntry(repository);
        assertThat(entry.getAction()).isEqualTo(TaskHistoryAction.UPDATED);
        assertThat(entry.getChanges()).extracting(TaskFieldChange::getField)
                .containsExactly("title", "tags");
        assertThat(entry.getChanges().get(0).getOldValue()).isEqualTo("Title");
        assertThat(entry.getChanges().get(0).getNewValue()).isEqualTo("New title");
        assertThat(entry.getChanges().get(1).getOldValue()).isEqualTo("urgent");
        assertThat(entry.getChanges().get(1).getNewValue()).isNull();
    }

    @Test
    void noOpUpdateRecordsNothing() throws Exception {
        TaskHistoryRepository repository = mock(TaskHistoryRepository.class);
        JpaTaskHistoryService service = recorder(repository);

        service.recordUpdated(service.snapshot(sampleTask()), sampleTask());

        verify(repository, never()).save(any());
    }

    @Test
    void deletionRecordsFinalSnapshot() throws Exception {
        TaskHistoryRepository repository = mock(TaskHistoryRepository.class);
        JpaTaskHistoryService service = recorder(repository);

        service.recordDeleted("task-1", service.snapshot(sampleTask()));

        TaskHistoryEntry entry = capturedEntry(repository);
        assertThat(entry.getAction()).isEqualTo(TaskHistoryAction.DELETED);
        assertThat(entry.getChanges()).allSatisfy(change -> assertThat(change.getNewValue()).isNull());
        assertThat(entry.getChanges()).extracting(TaskFieldChange::getOldValue)
                .contains("Title", "Backlog", "# Content", "urgent", "user-1, user-2");
    }

    @Test
    void actorIsTakenFromJwtInSecurityContext() throws Exception {
        TaskHistoryRepository repository = mock(TaskHistoryRepository.class);
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "none").subject("user-42").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));

        recorder(repository).recordCreated(sampleTask());

        assertThat(capturedEntry(repository).getActor()).isEqualTo("user-42");
    }

    @Test
    void attachmentAdditionIsRecordedWithFilename() throws Exception {
        TaskHistoryRepository repository = mock(TaskHistoryRepository.class);
        Attachment attachment = new Attachment("att-1", "task-1", "report.pdf", "application/pdf",
                12L, "stored.pdf", "user-1", Instant.now());

        recorder(repository).recordAttachmentAdded("task-1", attachment);

        TaskHistoryEntry entry = capturedEntry(repository);
        assertThat(entry.getAction()).isEqualTo(TaskHistoryAction.ATTACHMENT_ADDED);
        assertThat(entry.getChanges()).singleElement().satisfies(change -> {
            assertThat(change.getField()).isEqualTo("attachment");
            assertThat(change.getOldValue()).isNull();
            assertThat(change.getNewValue()).isEqualTo("report.pdf");
        });
    }

    private JpaTaskService taskService(TaskRepository tasks, TaskHistoryService history) throws Exception {
        JpaTaskService service = new JpaTaskService();
        setField(service, "taskRepository", tasks);
        setField(service, "statusRepository", mock(StatusRepository.class));
        setField(service, "tagRepository", mock(TagRepository.class));
        setField(service, "taskHistoryService", history);
        return service;
    }

    @Test
    void jpaCreateRecordsCreation() throws Exception {
        TaskRepository tasks = mock(TaskRepository.class);
        TaskHistoryService history = mock(TaskHistoryService.class);
        when(tasks.findById(any())).thenReturn(Optional.empty());
        when(tasks.save(any(Task.class))).thenAnswer(invocation -> invocation.getArgument(0));

        taskService(tasks, history).createTask(
                new TaskWithoutId(Set.of(), "Title", "Backlog", "Content", Set.of()));

        verify(history).recordCreated(any(Task.class));
    }

    @Test
    void jpaUpdateDiffsAgainstPersistedState() throws Exception {
        TaskRepository tasks = mock(TaskRepository.class);
        TaskHistoryService history = mock(TaskHistoryService.class);
        Task before = sampleTask();
        TaskSnapshotHolder holder = new TaskSnapshotHolder();
        when(tasks.findById("task-1")).thenReturn(Optional.of(before));
        when(history.snapshot(before)).thenReturn(holder.snapshot);
        when(tasks.save(any(Task.class))).thenAnswer(invocation -> invocation.getArgument(0));

        Task updated = sampleTask();
        updated.setStatus("Done");
        taskService(tasks, history).updateTask(updated);

        verify(history).recordUpdated(holder.snapshot, updated);
    }

    @Test
    void jpaUpdateClearsPersistenceContextBeforeSnapshotting() throws Exception {
        // Regression test: with Open EntityManager in View the controller
        // mutates the managed entity before calling updateTask, so findById
        // would return the already-mutated instance and no diff would be
        // recorded (the DB showed zero UPDATED entries). Clearing first
        // forces findById to reload the persisted state.
        TaskRepository tasks = mock(TaskRepository.class);
        TaskHistoryService history = mock(TaskHistoryService.class);
        JpaTaskService service = taskService(tasks, history);
        jakarta.persistence.EntityManager entityManager = mock(jakarta.persistence.EntityManager.class);
        setField(service, "entityManager", entityManager);
        when(tasks.findById("task-1")).thenReturn(Optional.of(sampleTask()));
        when(tasks.save(any(Task.class))).thenAnswer(invocation -> invocation.getArgument(0));

        service.updateTask(sampleTask());

        verify(entityManager).clear();
    }

    @Test
    void jpaDeleteRecordsDeletionOfPersistedState() throws Exception {
        TaskRepository tasks = mock(TaskRepository.class);
        TaskHistoryService history = mock(TaskHistoryService.class);
        Task before = sampleTask();
        TaskSnapshotHolder holder = new TaskSnapshotHolder();
        when(tasks.findById("task-1")).thenReturn(Optional.of(before));
        when(history.snapshot(before)).thenReturn(holder.snapshot);

        taskService(tasks, history).deleteTaskById("task-1");

        verify(tasks).deleteById("task-1");
        verify(history).recordDeleted("task-1", holder.snapshot);
    }

    @Test
    void statusRenameRecordsStatusChangeOnEveryAffectedTask() throws Exception {
        TaskRepository tasks = mock(TaskRepository.class);
        TaskHistoryService history = mock(TaskHistoryService.class);
        StatusRepository statuses = mock(StatusRepository.class);
        JpaTaskService service = taskService(tasks, history);
        setField(service, "statusRepository", statuses);

        when(statuses.findByNameIgnoreCase("QA"))
                .thenReturn(Optional.of(new com.github.jrohatsch.kanban.entity.Status("QA", 3)));
        when(statuses.findByNameIgnoreCase("Testing")).thenReturn(Optional.empty());
        when(tasks.findByStatus("QA")).thenReturn(List.of(sampleTask()));

        service.renameStatuses(List.of(
                new com.github.jrohatsch.kanban.dto.StatusRename("QA", "Testing")));

        verify(history).recordFieldChange("task-1", "status", "QA", "Testing");
        verify(tasks).updateStatusForTasks("QA", "Testing");
    }

    @Test
    void attachmentStoreRecordsAdditionOnTaskHistory() throws Exception {
        AttachmentRepository attachments = mock(AttachmentRepository.class);
        TaskRepository tasks = mock(TaskRepository.class);
        TaskHistoryService history = mock(TaskHistoryService.class);
        when(tasks.existsById("task-1")).thenReturn(true);
        when(attachments.save(any(Attachment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        JpaAttachmentService service = new JpaAttachmentService();
        setField(service, "attachmentRepository", attachments);
        setField(service, "taskRepository", tasks);
        setField(service, "taskHistoryService", history);
        setField(service, "uploadDir", tempDir.toString());

        MockMultipartFile file = new MockMultipartFile("file", "notes.txt", "text/plain",
                "hello".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        service.store("task-1", file, "user-1");

        ArgumentCaptor<Attachment> captor = ArgumentCaptor.forClass(Attachment.class);
        verify(history).recordAttachmentAdded(eq("task-1"), captor.capture());
        assertThat(captor.getValue().getOriginalFilename()).isEqualTo("notes.txt");
    }

    private record TaskSnapshotHolder(TaskHistoryService.TaskSnapshot snapshot) {
        TaskSnapshotHolder() {
            this(new TaskHistoryService.TaskSnapshot("Title", "Backlog", "# Content", "urgent", "user-1, user-2"));
        }
    }

    @Test
    void historyEndpointReturnsDtosForExistingTask() throws Exception {
        Tasks controller = historyController(
                Optional.of(sampleTask()),
                List.of(new TaskHistoryEntry("hist-1", "task-1", TaskHistoryAction.UPDATED, "user-1",
                        Instant.parse("2026-01-01T10:00:00Z"),
                        List.of(new TaskFieldChange("status", "Backlog", "Done")))));

        List<TaskHistoryResponse> result = controller.getTaskHistory("task-1");

        assertThat(result).singleElement().satisfies(entry -> {
            assertThat(entry.taskId()).isEqualTo("task-1");
            assertThat(entry.action()).isEqualTo(TaskHistoryAction.UPDATED);
            assertThat(entry.actor()).isEqualTo("user-1");
            assertThat(entry.changes()).singleElement().satisfies(change -> {
                assertThat(change.field()).isEqualTo("status");
                assertThat(change.oldValue()).isEqualTo("Backlog");
                assertThat(change.newValue()).isEqualTo("Done");
            });
        });
    }

    @Test
    void historyEndpointStillReturnsHistoryAfterTaskDeletion() throws Exception {
        Tasks controller = historyController(
                Optional.empty(),
                List.of(new TaskHistoryEntry("hist-2", "task-1", TaskHistoryAction.DELETED, "user-1",
                        Instant.parse("2026-01-02T10:00:00Z"), List.of())));

        assertThat(controller.getTaskHistory("task-1"))
                .singleElement()
                .satisfies(entry -> assertThat(entry.action()).isEqualTo(TaskHistoryAction.DELETED));
    }

    @Test
    void historyEndpointReturns404ForUnknownTaskWithoutHistory() throws Exception {
        Tasks controller = historyController(Optional.empty(), List.of());

        assertThatThrownBy(() -> controller.getTaskHistory("no-such-task"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    private Tasks historyController(Optional<Task> task, List<TaskHistoryEntry> history) throws Exception {
        TaskService taskService = mock(TaskService.class);
        TaskHistoryService historyService = mock(TaskHistoryService.class);
        when(taskService.getTaskById(any())).thenReturn(task);
        when(historyService.getHistoryForTask(any())).thenReturn(history);

        Tasks controller = new Tasks();
        setField(controller, "taskService", taskService);
        setField(controller, "taskHistoryService", historyService);
        return controller;
    }
}
