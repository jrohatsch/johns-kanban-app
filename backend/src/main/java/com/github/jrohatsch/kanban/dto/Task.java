package com.github.jrohatsch.kanban.dto;

import java.util.Set;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;

@Entity
public record Task(@Id String id, Set<String> tags, String status, String content) {

}
