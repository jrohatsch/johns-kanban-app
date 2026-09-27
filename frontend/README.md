# IronMD client

This is a SvelteKit web application that communicates with a Spring Boot REST API.

## Development

Install dependencies:

```sh
npm install
```

Run the app locally:

```sh
npm run dev -- --open
```

Set the API URL in a local environment file:

```sh
cp .env.example .env
```

Example `.env` file:

```env
VITE_API_BASE_URL=http://localhost:8080/api
```

## Production build

```sh
npm run build
npm run preview
```

## API contract

The frontend expects a REST API with endpoints similar to:

- `GET /api/tasks`
- `POST /api/tasks`
- `PUT /api/tasks/:id`
- `DELETE /api/tasks/:id`

The task payload should include:

```json
{
  "id": "task-123",
  "frontmatter": {
    "title": "Example task",
    "status": "ToDo",
    "tags": ["New"]
  },
  "markdown_content": "# Example\n\nTask body"
}
```

