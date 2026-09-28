package com.github.jrohatsch.kanban.dto;

import java.util.Set;

public record TaskWithoutId(Set<String> tags, String title, String status, String content) {

} 
    
