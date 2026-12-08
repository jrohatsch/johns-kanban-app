package com.github.jrohatsch.kanban.dto;

import java.util.Set;

public record TaskWithoutId(Set<String> tags, String title, String status, String content, Set<String> responsibleUsers) {

    public TaskWithoutId(Set<String> tags, String title, String status, String content) {
        this(tags, title, status, content, Set.of());
    }
}

