package com.github.jrohatsch.kanban.controller;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import com.github.jrohatsch.kanban.dto.AttachmentResponse;
import com.github.jrohatsch.kanban.entity.Attachment;
import com.github.jrohatsch.kanban.service.AttachmentService;
import com.github.jrohatsch.kanban.service.SseBroadcastService;

@Controller
@RequestMapping("/api/tasks/{taskId}/attachments")
public class Attachments {
    private static final Logger logger = LoggerFactory.getLogger(Attachments.class);

    @Autowired
    AttachmentService attachmentService;

    @Autowired
    SseBroadcastService sseBroadcastService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public @ResponseBody ResponseEntity<AttachmentResponse> upload(
            @PathVariable String taskId,
            @RequestPart("file") MultipartFile file,
            @AuthenticationPrincipal Jwt jwt) {
        logger.info("POST /api/tasks/{}/attachments requested: filename={}, size={}",
                taskId, file.getOriginalFilename(), file.getSize());
        Attachment saved = attachmentService.store(taskId, file, jwt == null ? null : jwt.getSubject());
        notifyUpdated();
        return ResponseEntity.status(HttpStatus.CREATED).body(AttachmentResponse.from(saved));
    }

    @GetMapping
    public @ResponseBody List<AttachmentResponse> list(@PathVariable String taskId) {
        logger.info("GET /api/tasks/{}/attachments requested", taskId);
        return attachmentService.listForTask(taskId).stream().map(AttachmentResponse::from).toList();
    }

    @GetMapping("/{attachmentId}")
    public ResponseEntity<Resource> download(
            @PathVariable String taskId,
            @PathVariable String attachmentId) {
        Attachment attachment = attachmentService.getForTask(taskId, attachmentId);
        Path storedFile = attachmentService.getStoredFile(attachment);
        if (!Files.exists(storedFile)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Attachment file not found");
        }
        Resource resource;
        try {
            resource = new UrlResource(storedFile.toUri());
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to read attachment");
        }

        MediaType mediaType = MediaType.APPLICATION_OCTET_STREAM;
        if (attachment.getContentType() != null) {
            try {
                mediaType = MediaType.parseMediaType(attachment.getContentType());
            } catch (Exception ignored) {
                // fall back to octet-stream, below
            }
        }

        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(attachment.getOriginalFilename(), StandardCharsets.UTF_8)
                .build();

        return ResponseEntity.ok()
                .contentType(mediaType)
                .contentLength(attachment.getFileSize())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .body(resource);
    }

    @DeleteMapping("/{attachmentId}")
    public void delete(
            @PathVariable String taskId,
            @PathVariable String attachmentId) {
        logger.info("DELETE /api/tasks/{}/attachments/{} requested", taskId, attachmentId);
        attachmentService.delete(taskId, attachmentId);
        notifyUpdated();
    }

    private void notifyUpdated() {
        sseBroadcastService.notifyBackendUpdated();
    }
}
