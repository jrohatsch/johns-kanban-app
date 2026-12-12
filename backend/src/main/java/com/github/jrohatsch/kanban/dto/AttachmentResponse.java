package com.github.jrohatsch.kanban.dto;

import java.time.Instant;

import com.github.jrohatsch.kanban.entity.Attachment;

public record AttachmentResponse(
        String id,
        String taskId,
        String originalFilename,
        String contentType,
        long fileSize,
        String uploadedBy,
        Instant createdAt,
        String downloadUrl) {

    public static AttachmentResponse from(Attachment attachment) {
        return new AttachmentResponse(
                attachment.getId(),
                attachment.getTaskId(),
                attachment.getOriginalFilename(),
                attachment.getContentType(),
                attachment.getFileSize(),
                attachment.getUploadedBy(),
                attachment.getCreatedAt(),
                "/api/tasks/" + attachment.getTaskId() + "/attachments/" + attachment.getId());
    }
}
