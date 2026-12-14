package com.github.jrohatsch.kanban.service.impl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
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
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;

import com.github.jrohatsch.kanban.dto.StatusRename;
import com.github.jrohatsch.kanban.dto.TaskWithoutId;
import com.github.jrohatsch.kanban.entity.Status;
import com.github.jrohatsch.kanban.entity.Tag;
import com.github.jrohatsch.kanban.entity.Task;
import com.github.jrohatsch.kanban.repository.StatusRepository;
import com.github.jrohatsch.kanban.repository.TagRepository;
import com.github.jrohatsch.kanban.repository.TaskRepository;
import com.github.jrohatsch.kanban.service.AttachmentService;
import com.github.jrohatsch.kanban.service.TaskHistoryService;
import com.github.jrohatsch.kanban.service.TaskService;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;

@Component
public class JpaTaskService implements TaskService {
    private static final List<String> DEFAULT_STATUS_NAMES = List.of("Backlog", "InProgress", "Done");

    @Autowired
    TaskRepository taskRepository;

    @Autowired
    StatusRepository statusRepository;

    @Autowired
    TagRepository tagRepository;

    @Autowired(required = false)
    AttachmentService attachmentService;

    @Autowired(required = false)
    TaskHistoryService taskHistoryService;

    @PersistenceContext
    EntityManager entityManager;

    private String normalizeStatusName(String status) {
        if (status == null) {
            return "";
        }

        String normalizedStatus = status.trim();
        if (normalizedStatus.startsWith("\"") && normalizedStatus.endsWith("\"")) {
            normalizedStatus = normalizedStatus.substring(1, normalizedStatus.length() - 1).trim();
        }

        return normalizedStatus;
    }

    private void reindexStatuses(List<Status> statuses) {
        for (int i = 0; i < statuses.size(); i++) {
            Status statusEntity = statuses.get(i);
            statusEntity.setIndex(i);
            statusRepository.save(statusEntity);
        }
    }

    @Override
    @Transactional
    public Task createTask(TaskWithoutId task) {
        String newID = UUID.randomUUID().toString();

        while (taskRepository.findById(newID).isPresent()) {
            newID = UUID.randomUUID().toString();
        }

        Task saved = taskRepository.save(new Task(newID, task.title(), resolveTags(task.tags()), task.status(), task.content(), task.responsibleUsers()));
        if (taskHistoryService != null) {
            taskHistoryService.recordCreated(saved);
        }
        return saved;
    }

    @Override
    @Transactional
    public Task copyTask(String id) {
        Task source = taskRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Task not found"));

        String newID = UUID.randomUUID().toString();
        while (taskRepository.findById(newID).isPresent()) {
            newID = UUID.randomUUID().toString();
        }

        Task saved = taskRepository.save(new Task(newID, source.getTitle(), resolveTags(source.getTags()),
                source.getStatus(), source.getContent(), source.getResponsibleUsers()));
        if (taskHistoryService != null) {
            taskHistoryService.recordCreated(saved);
        }
        if (attachmentService != null) {
            attachmentService.copyAllForTask(id, saved.getId());
        }
        return saved;
    }

    @Override
    public Optional<Task> getTaskById(String id) {
        return taskRepository.findById(id);
    }

    @Override
    @Transactional
    public Task updateTask(Task task) {
        // Snapshot the persisted state before merging: save() may overwrite
        // the loaded instance with the new values, erasing the diff.
        // Clearing the persistence context first is essential with Open
        // EntityManager in View: the controller may already have mutated
        // this very instance while it was managed, so findById would
        // return the mutated object from the identity map and the diff
        // would always be empty. clear() detaches it WITHOUT flushing
        // (the in-memory values on `task` remain for the merge below),
        // and findById then reloads the persisted state.
        if (entityManager != null) {
            entityManager.clear();
        }
        TaskHistoryService.TaskSnapshot before = null;
        if (taskHistoryService != null) {
            before = taskRepository.findById(task.getId())
                    .map(taskHistoryService::snapshot)
                    .orElse(null);
        }
        Task saved = taskRepository.save(task);
        if (before != null) {
            taskHistoryService.recordUpdated(before, saved);
        }
        return saved;
    }

    @Override
    @Transactional
    public void deleteTaskById(String id) {
        TaskHistoryService.TaskSnapshot before = null;
        if (taskHistoryService != null) {
            before = taskRepository.findById(id)
                    .map(taskHistoryService::snapshot)
                    .orElse(null);
        }
        if (attachmentService != null) {
            attachmentService.deleteAllForTask(id);
        }
        taskRepository.deleteById(id);
        if (before != null) {
            taskHistoryService.recordDeleted(id, before);
        }
    }

    @Override
    public Page<Task> getTasks(String title, String content, String status, List<String> tags, List<String> responsibleUsers, int page, int size) {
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

        if (responsibleUsers != null && !responsibleUsers.isEmpty()) {
            specification = specification.and((root, query, cb) -> {
                query.distinct(true);
                List<Predicate> userPredicates = new ArrayList<>();
                for (String userId : responsibleUsers) {
                    if (userId != null && !userId.isBlank()) {
                        userPredicates.add(cb.isMember(userId.trim(), root.<java.util.Set<String>>get("responsibleUsers")));
                    }
                }
                if (userPredicates.isEmpty()) {
                    return cb.conjunction();
                }
                return cb.and(userPredicates.toArray(new Predicate[0]));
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
        List<String> statuses = statusRepository.findAllByOrderByIndexAscNameAsc().stream()
                .map(Status::getName)
                .toList();

        if (statuses.isEmpty()) {
            for (int i = 0; i < DEFAULT_STATUS_NAMES.size(); i++) {
                String defaultStatus = DEFAULT_STATUS_NAMES.get(i);
                if (!statusRepository.existsByName(defaultStatus)) {
                    statusRepository.save(new Status(defaultStatus, i));
                }
            }
            statuses = statusRepository.findAllByOrderByIndexAscNameAsc().stream()
                    .map(Status::getName)
                    .toList();
        }

        return new PageImpl<>(statuses);
    }

    @Override
    public String createStatus(String status) {
        String normalizedStatus = normalizeStatusName(status);
        if (normalizedStatus.isEmpty()) {
            return "";
        }

        Optional<Status> existingStatus = statusRepository.findByNameIgnoreCase(normalizedStatus);
        if (existingStatus.isPresent()) {
            return existingStatus.get().getName();
        }

        int nextIndex = statusRepository.findAllByOrderByIndexAscNameAsc().size();
        return statusRepository.save(new Status(normalizedStatus, nextIndex)).getName();
    }

    @Override
    @Transactional
    public void setStatusIndex(String status, int index) {
        String normalizedStatus = normalizeStatusName(status);
        if (normalizedStatus.isEmpty()) {
            return;
        }

        Status targetStatus = statusRepository.findByNameIgnoreCase(normalizedStatus).orElse(null);
        if (targetStatus == null) {
            return;
        }

        List<Status> currentStatuses = statusRepository.findAllByOrderByIndexAscNameAsc();
        List<Status> reorderedStatuses = new ArrayList<>();
        for (Status currentStatus : currentStatuses) {
            if (!currentStatus.getName().equalsIgnoreCase(normalizedStatus)) {
                reorderedStatuses.add(currentStatus);
            }
        }

        int safeIndex = Math.max(0, index);
        safeIndex = Math.min(safeIndex, reorderedStatuses.size());
        reorderedStatuses.add(safeIndex, targetStatus);
        reindexStatuses(reorderedStatuses);
    }

    @Override
    @Transactional
    public void reorderStatuses(List<String> orderedStatuses) {
        if (orderedStatuses == null || orderedStatuses.isEmpty()) {
            return;
        }

        List<String> normalizedStatuses = orderedStatuses.stream()
                .map(this::normalizeStatusName)
                .filter(name -> !name.isEmpty())
                .distinct()
                .toList();

        if (normalizedStatuses.isEmpty()) {
            return;
        }

        List<Status> existingStatuses = statusRepository.findAllByOrderByIndexAscNameAsc();
        Map<String, Status> statusByName = existingStatuses.stream()
                .collect(Collectors.toMap(status -> status.getName(), Function.identity(), (first, second) -> first));

        List<Status> reorderedStatuses = new ArrayList<>();
        for (String orderedStatus : normalizedStatuses) {
            Status statusEntity = statusByName.get(orderedStatus);
            if (statusEntity != null) {
                reorderedStatuses.add(statusEntity);
                statusByName.remove(orderedStatus);
            }
        }

        for (Status remainingStatus : statusByName.values()) {
            reorderedStatuses.add(remainingStatus);
        }

        reindexStatuses(reorderedStatuses);
    }

    @Override
    @Transactional
    public List<String> renameStatuses(List<StatusRename> statusRenames) {
        if (statusRenames == null || statusRenames.isEmpty()) {
            return List.of();
        }

        Map<String, String> renameMap = new LinkedHashMap<>();
        Set<String> seenTargetNames = new LinkedHashSet<>();
        for (StatusRename statusRename : statusRenames) {
            if (statusRename == null) {
                continue;
            }

            String oldName = normalizeStatusName(statusRename.oldName());
            String newName = normalizeStatusName(statusRename.newName());
            if (oldName.isEmpty() || newName.isEmpty() || oldName.equalsIgnoreCase(newName)) {
                continue;
            }

            if (!seenTargetNames.add(newName.toLowerCase())) {
                continue;
            }

            renameMap.put(oldName, newName);
        }

        if (renameMap.isEmpty()) {
            return List.of();
        }

        List<String> renamedStatuses = new ArrayList<>();
        for (Map.Entry<String, String> renameEntry : renameMap.entrySet()) {
            String oldName = renameEntry.getKey();
            String newName = renameEntry.getValue();

            Status statusToRename = statusRepository.findByNameIgnoreCase(oldName).orElse(null);
            if (statusToRename == null) {
                continue;
            }

            boolean nameAlreadyExists = statusRepository.findByNameIgnoreCase(newName)
                    .filter(existingStatus -> !existingStatus.getName().equalsIgnoreCase(oldName))
                    .isPresent();
            if (nameAlreadyExists) {
                continue;
            }

            // The bulk update below bypasses entities, so record the status
            // change on every affected task explicitly, before it runs.
            if (taskHistoryService != null) {
                List<Task> affectedTasks = taskRepository.findByStatus(oldName);
                if (affectedTasks != null) {
                    for (Task affectedTask : affectedTasks) {
                        taskHistoryService.recordFieldChange(affectedTask.getId(), "status", oldName, newName);
                    }
                }
            }
            taskRepository.updateStatusForTasks(oldName, newName);
            statusRepository.delete(statusToRename);
            statusRepository.save(new Status(newName, statusToRename.getIndex()));
            renamedStatuses.add(newName);
        }

        return renamedStatuses;
    }

    @Override
    @Transactional
    public void deleteStatus(String status) {
        if (status == null || status.isBlank()) {
            return;
        }

        String trimmedStatus = normalizeStatusName(status);
        Status statusToDelete = statusRepository.findByNameIgnoreCase(trimmedStatus).orElse(null);
        if (statusToDelete == null) {
            return;
        }

        List<Status> remainingStatuses = statusRepository.findAllByOrderByIndexAscNameAsc().stream()
                .filter(existingStatus -> !existingStatus.getName().equalsIgnoreCase(trimmedStatus))
                .toList();

        String fallbackStatus = remainingStatuses.isEmpty() ? "Backlog" : remainingStatuses.get(0).getName();
        if (trimmedStatus.equalsIgnoreCase("Backlog") && !remainingStatuses.isEmpty()) {
            fallbackStatus = remainingStatuses.get(0).getName();
        }

        if (taskHistoryService != null && !trimmedStatus.equals(fallbackStatus)) {
            List<Task> affectedTasks = taskRepository.findByStatus(trimmedStatus);
            if (affectedTasks != null) {
                for (Task affectedTask : affectedTasks) {
                    taskHistoryService.recordFieldChange(affectedTask.getId(), "status", trimmedStatus, fallbackStatus);
                }
            }
        }
        taskRepository.updateStatusForTasks(trimmedStatus, fallbackStatus);
        statusRepository.delete(statusToDelete);
        reindexStatuses(remainingStatuses);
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

