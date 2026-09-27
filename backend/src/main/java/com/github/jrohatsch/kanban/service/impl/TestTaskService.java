package com.github.jrohatsch.kanban.service.impl;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.github.jrohatsch.kanban.dto.Task;
import com.github.jrohatsch.kanban.dto.TaskWithoutId;
import com.github.jrohatsch.kanban.service.TaskService;

@Component 
public class TestTaskService implements TaskService {

    @Override
    public Task createTask(TaskWithoutId task) {
        return new Task(UUID.randomUUID().toString(), task.tags(), task.status(), task.content());
    }

    @Override
    public Task getTaskById(String id) {
        Set<String> tags = new HashSet<>();

        tags.add("tagA");
        tags.add("tagB");

        String content = """
                # Heading 1
                ## Heading 2
                * unordered list item 1
                * unordered list item 2
                
                normal text
                """;

        String status = "Backlog";
        
        return new Task(id, tags,status, content);
    }

    @Override
    public Task updateTask(Task task) {
        // TODO Auto-generated method stub
        throw new UnsupportedOperationException("Unimplemented method 'updateTask'");
    }

    @Override
    public Task deleteTaskById(String id) {
        // TODO Auto-generated method stub
        throw new UnsupportedOperationException("Unimplemented method 'deleteTaskById'");
    }

    @Override
    public List<Task> getTasks() {
        List<Task> output = new ArrayList<>();
        for (int i=0;i<20;++i) {
            output.add(getTaskById("testTask%d".formatted(i)));
        }
        return output;
    }

    
}
