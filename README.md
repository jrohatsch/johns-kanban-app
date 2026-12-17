# John's Kanban

A self-hostable Kanban board: Svelte frontend, Java Spring Boot REST backend,
PostgreSQL, Keycloak login, Markdown tasks, live updates via SSE.

## Features

- Drag-and-drop board with custom columns, tags, filters, and search
- Markdown task editor with preview, links, attachments, and tickable checklists (`- [ ]`)
- Responsible users and per-user profiles
- Full change history per task, including content diffs
- Live updates across open clients (Server-Sent Events)
- Keycloak OIDC authentication (PKCE, registration, password reset)

## Quick start (Docker)

```sh
deploy/generate-certs.sh            # once; auto-detects your LAN IP
cd deploy && docker compose up -d --build
```

- App: **https://localhost:4173** — sign in as `demo-user` or `demo-admin` (password `change-me`)
- Other devices on your network: `https://<host-LAN-IP>:4173` (install the CA from `http://<host-LAN-IP>:4174/ca.crt` first)
- Keycloak admin: https://localhost:4173/auth/admin/ (`admin` / `admin`)

No `.env` file needed. Default credentials are for local use only — change them before exposing the app beyond your network.

## Live demo

A browser-only demo (mock backend in `localStorage`, no server or login)
is deployed to GitHub Pages [here](https://jrohatsch.github.io/johns-kanban-app/). Try it locally:

```sh
cd frontend
VITE_DEMO_MODE=true npm run dev    # http://localhost:5173
```

## Local development

```sh
cd deploy && docker compose up database keycloak   # backing services
cd ../backend && ./mvnw spring-boot:run            # http://localhost:8080
cd ../frontend && npm install && npm run dev       # http://localhost:5173
```

## Tech stack

| Layer | Technology |
|---|---|
| Frontend | SvelteKit, TypeScript, `adapter-static` |
| Backend | Java, Spring Boot, REST (+ OpenAPI/Swagger UI at `/v3/api-docs`) |
| Database | PostgreSQL |
| Auth | Keycloak (OIDC, PKCE) |
| Realtime | Server-Sent Events (`GET /api/tasks/stream`) |
| Deployment | Docker Compose; nginx serves the app and proxies `/api/` and `/auth/` same-origin |

## License

[MIT](LICENSE)
