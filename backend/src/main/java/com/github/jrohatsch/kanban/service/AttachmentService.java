package com.github.jrohatsch.kanban.service;

import java.nio.file.Path;
import java.util.List;

import org.springframework.web.multipart.MultipartFile;

import com.github.jrohatsch.kanban.entity.Attachment;

public interface AttachmentService {

    Attachment store(String taskId, MultipartFile file, String uploadedBy);

    List<Attachment> listForTask(String taskId);

    Attachment getForTask(String taskId, String attachmentId);

    Path getStoredFile(Attachment attachment);

    void delete(String taskId, String attachmentId);

    void deleteAllForTask(String taskId);

    /** Copies every attachment file + metadata from one task to another (used when duplicating a task). */
    void copyAllForTask(String sourceTaskId, String targetTaskId);
}
