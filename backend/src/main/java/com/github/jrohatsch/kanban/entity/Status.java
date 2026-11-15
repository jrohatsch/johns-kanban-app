package com.github.jrohatsch.kanban.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "status")
public class Status {
    @Id
    @Column(nullable = false, unique = true)
    private String name;

    @Column(name = "status_order", nullable = false)
    private int index;

    protected Status() {
    }

    public Status(String name) {
        this(name, 0);
    }

    public Status(String name, int index) {
        this.name = name;
        this.index = index;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public int getIndex() {
        return index;
    }

    public void setIndex(int index) {
        this.index = index;
    }
}
