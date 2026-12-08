package com.github.jrohatsch.kanban.entity;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;

@Entity
public class Task {
    @Id
    private String id;

    @ManyToMany
    @JoinTable(
        name = "task_tags",
        joinColumns = @JoinColumn(name = "task_id"),
        inverseJoinColumns = @JoinColumn(name = "tag_id")
    )
    private Set<Tag> tags = new LinkedHashSet<>();

    private String status;

    private String title;

    @Column(columnDefinition = "TEXT")
    private String content;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "task_responsible_users", joinColumns = @JoinColumn(name = "task_id"))
    @Column(name = "user_id", nullable = false)
    private Set<String> responsibleUsers = new LinkedHashSet<>();

    protected Task() {
    }

    public Task(String id, String title, Set<Tag> tags, String status, String content) {
        this(id, title, tags, status, content, null);
    }

    public Task(String id, String title, Set<Tag> tags, String status, String content, Set<String> responsibleUsers) {
        this.id = id;
        this.title = title;
        this.tags = tags == null ? new LinkedHashSet<>() : new LinkedHashSet<>(tags);
        this.status = status;
        this.content = content;
        setResponsibleUsers(responsibleUsers);
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    @JsonProperty("tags")
    public Set<String> getTags() {
        return tags == null ? new LinkedHashSet<>()
                : tags.stream().map(Tag::getName).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    @JsonIgnore
    public Set<Tag> getTagEntities() {
        return tags;
    }

    public void setTags(Set<Tag> tags) {
        this.tags = tags == null ? new LinkedHashSet<>() : new LinkedHashSet<>(tags);
    }

    public String getTitle() {
        return this.title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public Set<String> getResponsibleUsers() {
        return responsibleUsers == null ? new LinkedHashSet<>() : new LinkedHashSet<>(responsibleUsers);
    }

    public void setResponsibleUsers(Set<String> responsibleUsers) {
        this.responsibleUsers = new LinkedHashSet<>();
        if (responsibleUsers != null) {
            responsibleUsers.stream()
                    .filter(userId -> userId != null && !userId.isBlank())
                    .map(String::trim)
                    .forEach(this.responsibleUsers::add);
        }
    }
}
