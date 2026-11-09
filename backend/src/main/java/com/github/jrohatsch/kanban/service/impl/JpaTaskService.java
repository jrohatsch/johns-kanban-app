package com.github.jrohatsch.kanban.service.impl;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.github.jrohatsch.kanban.dto.TaskWithoutId;
import com.github.jrohatsch.kanban.entity.Status;
import com.github.jrohatsch.kanban.entity.Tag;
import com.github.jrohatsch.kanban.entity.Task;
import com.github.jrohatsch.kanban.repository.StatusRepository;
import com.github.jrohatsch.kanban.repository.TagRepository;
import com.github.jrohatsch.kanban.repository.TaskRepository;
import com.github.jrohatsch.kanban.service.TaskService;

import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;

@Component
public class JpaTaskService implements TaskService {
    @Autowired
    TaskRepository taskRepository;

    @Autowired
    StatusRepository statusRepository;

    @Autowired
    TagRepository tagRepository;

    @Override
    public Task createTask(TaskWithoutId task) {
        String newID = UUID.randomUUID().toString();

        while (taskRepository.findById(newID).isPresent()) {
            newID = UUID.randomUUID().toString();
        }

        return taskRepository.save(new Task(newID, task.title(), resolveTags(task.tags()), task.status(), task.content()));
    }

    @Override
    public Optional<Task> getTaskById(String id) {
        return taskRepository.findById(id);
    }

    @Override
    public Task updateTask(Task task) {
        return taskRepository.save(task);
    }

    @Override
    public void deleteTaskById(String id) {
        taskRepository.deleteById(id);
    }

    @Override
    public Page<Task> getTasks(String title, String content, String status, List<String> tags, int page, int size) {
        Specification<Task> specification = (root, query, cb) -> {
            query.distinct(true);
            return cb.conjunction();
        };

        if (title != null && !title.isBlank()) {
            specification = specification.and((root, query, cb) ->
                cb.like(cb.lower(root.get("title")), "%" + title.toLowerCase() + "%"));
        }

        if (content != null && !content.isBlank()) {
            specification = specification.and((root, query, cb) ->
                cb.like(cb.lower(root.get("content")), "%" + content.toLowerCase() + "%"));
        }

        if (status != null && !status.isBlank()) {
            specification = specification.and((root, query, cb) ->
                cb.equal(cb.lower(root.get("status")), status.toLowerCase()));
        }

        if (tags != null && !tags.isEmpty()) {
            specification = specification.and((root, query, cb) -> {
                query.distinct(true);
                List<Predicate> tagPredicates = new ArrayList<>();
                for (String tag : tags) {
                    if (tag != null && !tag.isBlank()) {
                        String normalizedTag = tag.trim();
                        tagPredicates.add(
                            cb.equal(cb.lower(root.join("tags", JoinType.INNER).get("name")), normalizedTag.toLowerCase()));
                    }
                }
                if (tagPredicates.isEmpty()) {
                    return cb.conjunction();
                }
                return cb.and(tagPredicates.toArray(new Predicate[0]));
            });
        }

        int safePage = Math.max(page, 0);
        int safeSize = Math.max(size, 1);
        return taskRepository.findAll(specification, PageRequest.of(safePage, safeSize));
    }

    @Override
    public Page<String> getTags() {
        List<String> tags = tagRepository.findAll().stream()
                .map(Tag::getName)
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
        return new PageImpl<>(tags);
    }

    @Override
    public Page<String> getStatuses() {
        List<String> statuses = statusRepository.findAllByOrderByNameAsc().stream()
                .map(Status::getName)
                .toList();

        if (statuses.isEmpty()) {
            List<String> defaultStatuses = List.of("Backlog", "InProgress", "Done");
            for (String defaultStatus : defaultStatuses) {
                if (!statusRepository.existsByName(defaultStatus)) {
                    statusRepository.save(new Status(defaultStatus));
                }
            }
            statuses = statusRepository.findAllByOrderByNameAsc().stream()
                    .map(Status::getName)
                    .toList();
        }

        return new PageImpl<>(statuses);
    }

    @Override
    public String createStatus(String status) {
        if (status == null) {
            return "";
        }

        String normalizedStatus = status.trim();
        if (normalizedStatus.isEmpty()) {
            return "";
        }

        if (normalizedStatus.startsWith("\"") && normalizedStatus.endsWith("\"")) {
            normalizedStatus = normalizedStatus.substring(1, normalizedStatus.length() - 1).trim();
        }

        if (normalizedStatus.isEmpty()) {
            return "";
        }

        if (statusRepository.existsByName(normalizedStatus)) {
            return normalizedStatus;
        }

        return statusRepository.save(new Status(normalizedStatus)).getName();
    }

    @Override
    @Transactional
    public void deleteStatus(String status) {
        if (status == null || status.isBlank()) {
            return;
        }

        String trimmedStatus = status.trim();
        List<String> remainingStatuses = statusRepository.findAllByOrderByNameAsc().stream()
                .map(Status::getName)
                .filter(name -> !name.equalsIgnoreCase(trimmedStatus))
                .toList();

        String fallbackStatus = remainingStatuses.isEmpty() ? "Backlog" : remainingStatuses.get(0);
        if (trimmedStatus.equalsIgnoreCase("Backlog") && !remainingStatuses.isEmpty()) {
            fallbackStatus = remainingStatuses.get(0);
        }

        taskRepository.updateStatusForTasks(trimmedStatus, fallbackStatus);
        statusRepository.deleteByName(trimmedStatus);
    }

    @Override
    public Set<Tag> resolveTags(Set<String> tagNames) {
        if (tagNames == null || tagNames.isEmpty()) {
            return new LinkedHashSet<>();
        }

        Set<String> normalizedNames = tagNames.stream()
                .filter(tagName -> tagName != null && !tagName.isBlank())
                .map(tagName -> tagName.trim())
                .collect(Collectors.toCollection(LinkedHashSet::new));

        if (normalizedNames.isEmpty()) {
            return new LinkedHashSet<>();
        }

        Map<String, Tag> existingTags = tagRepository.findAllByNameIn(normalizedNames).stream()
                .collect(Collectors.toMap(Tag::getName, Function.identity(), (existing, duplicate) -> existing));

        Set<Tag> resolvedTags = new LinkedHashSet<>();
        for (String tagName : normalizedNames) {
            Tag existingTag = existingTags.get(tagName);
            if (existingTag == null) {
                existingTag = tagRepository.save(new Tag(UUID.randomUUID().toString(), tagName));
            }
            resolvedTags.add(existingTag);
        }

        return resolvedTags;
    }
}

