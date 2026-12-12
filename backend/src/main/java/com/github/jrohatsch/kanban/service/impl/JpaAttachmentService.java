package com.github.jrohatsch.kanban.service.impl;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.github.jrohatsch.kanban.entity.Attachment;
import com.github.jrohatsch.kanban.repository.AttachmentRepository;
import com.github.jrohatsch.kanban.repository.TaskRepository;
import com.github.jrohatsch.kanban.service.AttachmentService;

@Component
public class JpaAttachmentService implements AttachmentService {

    @Autowired
    AttachmentRepository attachmentRepository;

    @Autowired
    TaskRepository taskRepository;

    @Value("${kanban.attachment-upload-dir:./uploads/attachments}")
    private String uploadDir;

    @Override
    public Attachment store(String taskId, MultipartFile file, String uploadedBy) {
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No file provided");
        }
        if (!taskRepository.existsById(taskId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found");
        }

        String originalFilename = sanitizeOriginalFilename(file.getOriginalFilename());
        String storedFilename = UUID.randomUUID() + sanitizeExtension(originalFilename);
        Path dir = Paths.get(uploadDir).toAbsolutePath().normalize();
        Path target = dir.resolve(storedFilename).normalize();

        // Stream the upload to disk; never load it into memory and never reject
        // it for its size (multipart limits are configured to -1/unlimited).
        long written;
        try {
            Files.createDirectories(dir);
            try (InputStream in = file.getInputStream()) {
                written = Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to save attachment");
        }

        String contentType = file.getContentType();
        if (contentType == null || contentType.isBlank()) {
            contentType = "application/octet-stream";
        }

        Attachment attachment = new Attachment(
                UUID.randomUUID().toString(),
                taskId,
                originalFilename,
                contentType,
                written,
                storedFilename,
                uploadedBy,
                Instant.now());
        try {
            return attachmentRepository.save(attachment);
        } catch (RuntimeException e) {
            try {
                Files.deleteIfExists(target);
            } catch (IOException ignored) {
                // best effort
            }
            throw e;
        }
    }

    @Override
    public List<Attachment> listForTask(String taskId) {
        if (!taskRepository.existsById(taskId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found");
        }
        return attachmentRepository.findByTaskIdOrderByCreatedAtAsc(taskId);
    }

    @Override
    public Attachment getForTask(String taskId, String attachmentId) {
        return attachmentRepository.findByIdAndTaskId(attachmentId, taskId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Attachment not found"));
    }

    @Override
    public Path getStoredFile(Attachment attachment) {
        Path dir = Paths.get(uploadDir).toAbsolutePath().normalize();
        Path file = dir.resolve(attachment.getStoredFilename()).normalize();
        if (!file.startsWith(dir)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Attachment not found");
        }
        return file;
    }

    @Override
    @Transactional
    public void delete(String taskId, String attachmentId) {
        Attachment attachment = getForTask(taskId, attachmentId);
        deleteStoredFile(attachment);
        attachmentRepository.delete(attachment);
    }

    @Override
    @Transactional
    public void deleteAllForTask(String taskId) {
        List<Attachment> attachments = attachmentRepository.findByTaskIdOrderByCreatedAtAsc(taskId);
        for (Attachment attachment : attachments) {
            deleteStoredFile(attachment);
        }
        attachmentRepository.deleteByTaskId(taskId);
    }

    private void deleteStoredFile(Attachment attachment) {
        try {
            Files.deleteIfExists(getStoredFile(attachment));
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to delete attachment file");
        }
    }

    static String sanitizeOriginalFilename(String name) {
        if (name == null || name.isBlank()) {
            return "attachment";
        }
        String base = Paths.get(name).getFileName() == null ? name : Paths.get(name).getFileName().toString();
        base = base.replaceAll("[\\r\\n\\u0000]", "").trim();
        return base.isBlank() ? "attachment" : base;
    }

    static String sanitizeExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        String ext = filename.substring(dot + 1).replaceAll("[^A-Za-z0-9]", "");
        if (ext.isEmpty() || ext.length() > 10) {
            return "";
        }
        return "." + ext;
    }
}
