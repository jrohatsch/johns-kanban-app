package com.github.jrohatsch.kanban;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.github.jrohatsch.kanban.entity.Attachment;
import com.github.jrohatsch.kanban.repository.AttachmentRepository;
import com.github.jrohatsch.kanban.repository.TaskRepository;
import com.github.jrohatsch.kanban.service.impl.JpaAttachmentService;

class AttachmentTest {

    @TempDir
    Path tempDir;

    private void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    private JpaAttachmentService service(AttachmentRepository attachments, TaskRepository tasks) throws Exception {
        JpaAttachmentService service = new JpaAttachmentService();
        setField(service, "attachmentRepository", attachments);
        setField(service, "taskRepository", tasks);
        setField(service, "uploadDir", tempDir.toString());
        return service;
    }

    @Test
    void storeSavesFileAndMetadata() throws Exception {
        AttachmentRepository attachments = mock(AttachmentRepository.class);
        TaskRepository tasks = mock(TaskRepository.class);
        when(tasks.existsById("task-1")).thenReturn(true);
        when(attachments.save(org.mockito.ArgumentMatchers.any(Attachment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        byte[] content = "hello attachment".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "../evil/report.pdf", "application/pdf", content);

        Attachment saved = service(attachments, tasks).store("task-1", file, "user-1");

        assertThat(saved.getTaskId()).isEqualTo("task-1");
        assertThat(saved.getOriginalFilename()).isEqualTo("report.pdf");
        assertThat(saved.getContentType()).isEqualTo("application/pdf");
        assertThat(saved.getFileSize()).isEqualTo(content.length);
        assertThat(saved.getUploadedBy()).isEqualTo("user-1");
        assertThat(saved.getCreatedAt()).isNotNull();

        Path stored = tempDir.resolve(saved.getStoredFilename());
        assertThat(stored).exists();
        assertThat(Files.readAllBytes(stored)).isEqualTo(content);
        verify(attachments).save(org.mockito.ArgumentMatchers.any(Attachment.class));
    }

    @Test
    void storeHasNoSizeLimit() throws Exception {
        AttachmentRepository attachments = mock(AttachmentRepository.class);
        TaskRepository tasks = mock(TaskRepository.class);
        when(tasks.existsById("task-1")).thenReturn(true);
        when(attachments.save(org.mockito.ArgumentMatchers.any(Attachment.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        // Reports an enormous size; the service must stream it to disk instead of rejecting it.
        MultipartFile huge = mock(MultipartFile.class);
        when(huge.isEmpty()).thenReturn(false);
        when(huge.getSize()).thenReturn(Long.MAX_VALUE / 2);
        when(huge.getOriginalFilename()).thenReturn("huge.bin");
        when(huge.getContentType()).thenReturn("application/octet-stream");
        when(huge.getInputStream()).thenReturn(new ByteArrayInputStream(new byte[] { 1, 2, 3 }));

        Attachment saved = service(attachments, tasks).store("task-1", huge, null);

        assertThat(saved.getFileSize()).isEqualTo(3);
        assertThat(tempDir.resolve(saved.getStoredFilename())).exists();
    }

    @Test
    void storeRejectsUnknownTaskAndEmptyFile() throws Exception {
        AttachmentRepository attachments = mock(AttachmentRepository.class);
        TaskRepository tasks = mock(TaskRepository.class);
        when(tasks.existsById("missing")).thenReturn(false);
        when(tasks.existsById("task-1")).thenReturn(true);

        JpaAttachmentService service = service(attachments, tasks);
        MockMultipartFile file = new MockMultipartFile("file", "a.txt", "text/plain", new byte[] { 1 });

        assertThatThrownBy(() -> service.store("missing", file, null))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));

        MockMultipartFile empty = new MockMultipartFile("file", "a.txt", "text/plain", new byte[0]);
        assertThatThrownBy(() -> service.store("task-1", empty, null))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void deleteRemovesStoredFileAndMetadata() throws Exception {
        AttachmentRepository attachments = mock(AttachmentRepository.class);
        TaskRepository tasks = mock(TaskRepository.class);
        Path stored = tempDir.resolve("stored.txt");
        Files.writeString(stored, "data", StandardCharsets.UTF_8);
        Attachment attachment = new Attachment("att-1", "task-1", "a.txt", "text/plain", 4, "stored.txt", "user-1",
                Instant.now());
        when(attachments.findByIdAndTaskId("att-1", "task-1")).thenReturn(Optional.of(attachment));

        service(attachments, tasks).delete("task-1", "att-1");

        assertThat(stored).doesNotExist();
        verify(attachments).delete(attachment);
    }

    @Test
    void getForTaskRejectsAttachmentOfAnotherTask() throws Exception {
        AttachmentRepository attachments = mock(AttachmentRepository.class);
        TaskRepository tasks = mock(TaskRepository.class);
        when(attachments.findByIdAndTaskId("att-1", "other")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service(attachments, tasks).getForTask("other", "att-1"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void listForTaskRequiresExistingTask() throws Exception {
        AttachmentRepository attachments = mock(AttachmentRepository.class);
        TaskRepository tasks = mock(TaskRepository.class);
        when(tasks.existsById("task-1")).thenReturn(true);
        when(tasks.existsById("missing")).thenReturn(false);
        when(attachments.findByTaskIdOrderByCreatedAtAsc("task-1")).thenReturn(List.of());

        JpaAttachmentService service = service(attachments, tasks);
        assertThat(service.listForTask("task-1")).isEmpty();
        assertThatThrownBy(() -> service.listForTask("missing"))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }
}
