package com.github.jrohatsch.kanban.controller;

import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import com.github.jrohatsch.kanban.entity.Tag;
import com.github.jrohatsch.kanban.repository.TagRepository;
import com.github.jrohatsch.kanban.service.SseBroadcastService;

@Controller
@RequestMapping("/api/tags")
public class Tags {
    private static final Logger logger = LoggerFactory.getLogger(Tags.class);

    @Autowired
    TagRepository tagRepository;

    @Autowired
    SseBroadcastService sseBroadcastService;

    @GetMapping("")
    public @ResponseBody List<Tag> getTags() {
        logger.info("GET /api/tags requested");
        return tagRepository.findAll();
    }

    @PostMapping("/create")
    public @ResponseBody Tag createTag(@RequestBody Tag tag) {
        logger.info("POST /api/tags/create requested: tag={}", tag);
        if (tag == null || tag.getName() == null || tag.getName().isBlank()) {
            logger.warn("POST /api/tags/create rejected: tag name missing");
            throw new IllegalArgumentException("Tag name is required");
        }

        String normalizedName = tag.getName().trim();
        Tag createdTag = tagRepository.findByName(normalizedName)
                .orElseGet(() -> tagRepository.save(new Tag(UUID.randomUUID().toString(), normalizedName)));
        logger.info("Resolved tag: {}", createdTag);
        sseBroadcastService.notifyBackendUpdated();

        return createdTag;
    }
}