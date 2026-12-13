package com.github.jrohatsch.kanban.entity;

/** Kind of change a {@link TaskHistoryEntry} describes. */
public enum TaskHistoryAction {
    CREATED,
    UPDATED,
    DELETED,
    ATTACHMENT_ADDED,
    ATTACHMENT_DELETED
}
