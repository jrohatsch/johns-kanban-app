# Self-hostable Kanban Board 

## Tech Stack

**Database:** PostgreSQL  
**Identity Provider:** Keycloak  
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

app_user
|id|name|picture|
|--|----|-------|
|user-1|Alice||
|user-2|Bob||

task_responsible_users
|task_id|user_id|
|-------|-------|
|abc|user-1|
|abc|user-2|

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

## Task change history

Every change to a task is recorded in the backend (tables `task_history` /
`task_history_change`, created by `schema.sql`): creation, field updates
(title, status, content, tags, responsible users), attachment uploads and
removals, bulk status renames/removals, and deletion. Each entry stores the
acting user (Keycloak JWT subject, `null` for system changes), a timestamp,
and the per-field old/new values (full markdown for `content`). No-op
updates record nothing. History intentionally has no foreign key to `task`,
so the history of a deleted task remains queryable.

```
GET /api/tasks/{id}/history
```

Returns the entries newest-first as
`[{id, taskId, action, actor, createdAt, changes: [{field, oldValue, newValue}]}]`
(`action` is one of `CREATED`, `UPDATED`, `DELETED`, `ATTACHMENT_ADDED`,
`ATTACHMENT_DELETED`; a `null` old/new value means the field was unset on
that side). An id that never existed yields `404`; tasks created before
tracking began return an empty list. Recording happens in the same
transaction as the change itself (`JpaTaskService` / `JpaAttachmentService`
via `TaskHistoryService`), so rolled-back changes leave no history behind.

## Keycloak authentication

The app uses Keycloak with the OIDC Authorization Code Flow and PKCE. Keycloak stores its realm, users, credentials, roles, and sessions in the dedicated `keycloak` PostgreSQL database. Password recovery, MFA, and account sessions are managed by Keycloak; the Java backend never receives or stores passwords.

For local Docker use:

1. Start the services with `cd deploy && sudo docker compose up`.
2. Open `http://localhost:8180/admin` and sign in with `admin` / `admin`.
3. The `kanban` realm is imported automatically from `deploy/keycloak/kanban-realm.json`.
4. The demo accounts are `demo-user` and `demo-admin`; their temporary password is `change-me`.
5. Open `http://localhost:4173` and sign in with either account.

The imported realm allows account registration and password reset. For production, use HTTPS, unique admin credentials, persistent Keycloak storage, valid hostnames, and environment-managed secrets.