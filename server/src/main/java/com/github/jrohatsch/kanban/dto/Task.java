package com.github.jrohatsch.kanban.dto;

import java.util.Set;

public record Task(String id, Set<String> tags, String status, String content) {

}
