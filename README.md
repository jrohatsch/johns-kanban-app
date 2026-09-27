# Self-hostable Kanban Board 

## Tech Stack

**Database:** PostgreSQL  
**Backend:** Java Spring Boot Application  
**Backend-Frontend-Interface:** REST Interface, OpenApi Specification available [here](api-docs.json)  
**Frontend:** Webapp Svelte.js

## SQL Tables

Example rows:

task
|id|status|content|
|--|------|-------|
|abc|Backlog|"# Hello"|

task_tags
|task_id|tag|
|-------|---|
|abc|New|
|abc|urgent|
