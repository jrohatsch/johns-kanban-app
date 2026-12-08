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

tag
|id|name|
|--|----|
|tag-1|New|
|tag-2|urgent|

task_tags
|task_id|tag_id|
|-------|------|
|abc|tag-1|
|abc|tag-2|

## Run commands

**Database Only**

```sh
cd deploy
docker-compose up database
```

**Backend**

```sh
cd backend
./mvnw spring-boot:run
```

**Frontend**

```sh
cd frontend
npm run dev
```