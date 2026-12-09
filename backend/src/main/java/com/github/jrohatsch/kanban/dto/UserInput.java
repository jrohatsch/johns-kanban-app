package com.github.jrohatsch.kanban.dto;

public record UserInput(String name, String picture, String password) {
    public UserInput(String name, String picture) {
        this(name, picture, null);
    }
}
