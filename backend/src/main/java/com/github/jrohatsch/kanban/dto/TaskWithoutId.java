package com.github.jrohatsch.kanban.dto;

import java.util.Set;

public record TaskWithoutId(Set<String> tags, String status, String content) {

} 
    
