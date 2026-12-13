package com.github.jrohatsch.kanban.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * A single field-level diff inside a {@link TaskHistoryEntry}:
 * {@code field} changed from {@code oldValue} to {@code newValue}.
 * A {@code null} value means the field was unset on that side
 * (e.g. every old value of a CREATED entry, every new value of a DELETED one).
 * Values are stored verbatim (TEXT), so {@code content} keeps the full
 * markdown text before/after the change.
 */
@Embeddable
public class TaskFieldChange {

    @Column(name = "field_name", nullable = false)
    private String field;

    @Column(name = "old_value", columnDefinition = "TEXT")
    private String oldValue;

    @Column(name = "new_value", columnDefinition = "TEXT")
    private String newValue;

    protected TaskFieldChange() {
    }

    public TaskFieldChange(String field, String oldValue, String newValue) {
        this.field = field;
        this.oldValue = oldValue;
        this.newValue = newValue;
    }

    public String getField() {
        return field;
    }

    public void setField(String field) {
        this.field = field;
    }

    public String getOldValue() {
        return oldValue;
    }

    public void setOldValue(String oldValue) {
        this.oldValue = oldValue;
    }

    public String getNewValue() {
        return newValue;
    }

    public void setNewValue(String newValue) {
        this.newValue = newValue;
    }
}
