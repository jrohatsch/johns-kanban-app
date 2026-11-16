package com.github.jrohatsch.kanban.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import com.github.jrohatsch.kanban.entity.Tag;
import com.github.jrohatsch.kanban.repository.TagRepository;

@Controller
@RequestMapping("/api/tags")
public class Tags {
    @Autowired
    TagRepository tagRepository;

    @GetMapping("")
    public @ResponseBody List<Tag> getTags() {
        return tagRepository.findAll();
    }

    @PostMapping("/create")
    public @ResponseBody Tag createTag(@RequestBody Tag tag) {
        if (tag == null || tag.getName() == null || tag.getName().isBlank()) {
            throw new IllegalArgumentException("Tag name is required");
        }

        String normalizedName = tag.getName().trim();
        return tagRepository.findByName(normalizedName)
                .orElseGet(() -> tagRepository.save(new Tag(UUID.randomUUID().toString(), normalizedName)));
    }
}