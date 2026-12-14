import type {
    Task,
    TaskAttachment,
    TaskHistoryEntry,
    TaskInput,
    TaskPage,
    UserAccount,
} from "$lib/api";

/**
 * Browser-only demo mode (GitHub Pages): Pages serves static files only, so
 * the Java backend/PostgreSQL/Keycloak cannot run there. In demo mode a mock
 * backend is installed over `window.fetch`: all `/api/...` requests are
 * served from a seeded store persisted in localStorage. No network, no auth,
 * and SSE is replaced by cross-tab `storage` events.
 */
export const DEMO_MODE = import.meta.env.VITE_DEMO_MODE === "true";

const STORAGE_KEY = "kanban-demo-v1";
const CURRENT_USER_ID = "demo-user";

type DemoStore = {
    statuses: string[];
    tasks: Task[];
    users: UserAccount[];
    tags: string[];
    attachments: TaskAttachment[];
    history: TaskHistoryEntry[];
};

let store: DemoStore = loadStore();
let installed = false;

function seedStore(): DemoStore {
    const users: UserAccount[] = [
        { id: CURRENT_USER_ID, name: "Demo User" },
        { id: "user-ada", name: "Ada Lovelace" },
        { id: "user-grace", name: "Grace Hopper" },
    ];
    const tasks: Task[] = [
        {
            id: "demo-task-1",
            title: "Welcome to the demo board",
            tags: ["demo"],
            status: "Backlog",
            responsibleUsers: [CURRENT_USER_ID],
            content:
                "# Welcome!\n\nThis is a **browser-only demo** — everything you change is stored in your browser's localStorage and never leaves your device.\n\nTry it out:\n\n- [ ] Drag this card to another column\n- [x] Create a new task\n- [ ] Tick these checkboxes in the preview\n- [ ] Check the [SvelteKit docs](https://svelte.dev/docs/kit)\n",
        },
        {
            id: "demo-task-2",
            title: "Plan the next release",
            tags: ["urgent", "planning"],
            status: "In Progress",
            responsibleUsers: [CURRENT_USER_ID, "user-ada"],
            content:
                "## Release checklist\n\n- [x] Draft feature list\n- [x] Estimate effort\n- [ ] Book the release train\n- [ ] Write the changelog\n\n> Tick the boxes in the preview — the markdown source updates itself.\n",
        },
        {
            id: "demo-task-3",
            title: "Write user documentation",
            tags: ["docs"],
            status: "In Progress",
            responsibleUsers: ["user-grace"],
            content:
                "Document the main flows:\n\n1. Creating and editing tasks\n2. Attaching files and images\n3. Board editing mode (columns, tags, filters)\n\nSee also the [Markdown guide](https://www.markdownguide.org). Attachments uploaded here are demo-only copies.\n",
        },
        {
            id: "demo-task-4",
            title: "Review open pull requests",
            tags: ["urgent"],
            status: "Backlog",
            responsibleUsers: [],
            content: "Two PRs are waiting for review. Please leave comments on the edge cases around drag & drop.\n",
        },
        {
            id: "demo-task-5",
            title: "Design new logo",
            tags: ["design"],
            status: "Done",
            responsibleUsers: ["user-ada", "user-grace"],
            content: "Final logo approved 🎉\n\n- [x] First draft\n- [x] Feedback round\n- [x] Final export (SVG + PNG)\n",
        },
    ];
    const now = Date.now();
    const history: TaskHistoryEntry[] = tasks.map((task, index) => ({
        id: `demo-history-${task.id}`,
        taskId: task.id,
        action: "CREATED",
        actor: CURRENT_USER_ID,
        createdAt: new Date(now - (tasks.length - index) * 60_000).toISOString(),
        changes: [
            { field: "title", oldValue: null, newValue: task.title ?? null },
            { field: "status", oldValue: null, newValue: task.status ?? null },
            { field: "content", oldValue: null, newValue: task.content ?? "" },
        ],
    }));
    return {
        statuses: ["Backlog", "In Progress", "Done"],
        tasks,
        users,
        tags: ["demo", "urgent", "planning", "docs", "design"],
        attachments: [],
        history,
    };
}

function loadStore(): DemoStore {
    if (typeof localStorage === "undefined") return seedStore(); // SSR/prerender
    try {
        const raw = localStorage.getItem(STORAGE_KEY);
        if (raw) {
            const parsed = JSON.parse(raw) as Partial<DemoStore>;
            if (Array.isArray(parsed.tasks) && Array.isArray(parsed.statuses) && Array.isArray(parsed.users)) {
                return {
                    statuses: parsed.statuses,
                    tasks: parsed.tasks,
                    users: parsed.users,
                    tags: parsed.tags ?? [],
                    attachments: parsed.attachments ?? [],
                    history: parsed.history ?? [],
                };
            }
        }
    } catch {
        // corrupted storage -> reseed below
    }
    return seedStore();
}

function saveStore() {
    if (typeof localStorage === "undefined") return;
    try {
        localStorage.setItem(STORAGE_KEY, JSON.stringify(store));
    } catch {
        // Quota exceeded (large data-URL attachments/pictures): drop embedded
        // file contents and retry once so the board keeps working.
        for (const attachment of store.attachments) {
            if (attachment.downloadUrl.startsWith("data:")) attachment.downloadUrl = "";
        }
        for (const user of store.users) {
            if (user.picture?.startsWith("data:") && user.picture.length > 200_000) user.picture = undefined;
        }
        try {
            localStorage.setItem(STORAGE_KEY, JSON.stringify(store));
        } catch {
            // give up persisting; the in-memory demo still works this session
        }
    }
}

/** Reset the demo to its seeded state (reloads the page). */
export function resetDemoData() {
    try {
        localStorage.removeItem(STORAGE_KEY);
    } catch {
        // ignore
    }
    window.location.reload();
}

function renderSet(values: string[] | undefined): string | null {
    if (!values || values.length === 0) return null;
    return [...values].sort((a, b) => a.localeCompare(b)).join(", ");
}

function recordHistory(taskId: string, action: TaskHistoryEntry["action"], changes: TaskHistoryEntry["changes"]) {
    store.history.push({
        id: crypto.randomUUID(),
        taskId,
        action,
        actor: CURRENT_USER_ID,
        createdAt: new Date().toISOString(),
        changes,
    });
}

function diffChanges(before: Task, after: TaskInput): TaskHistoryEntry["changes"] {
    const changes: TaskHistoryEntry["changes"] = [];
    const fields: [string, string | null, string | null][] = [
        ["title", before.title ?? null, after.title ?? null],
        ["status", before.status ?? null, after.status ?? null],
        ["content", before.content ?? null, after.content ?? null],
        ["tags", renderSet(before.tags), renderSet(after.tags)],
        ["responsibleUsers", renderSet(before.responsibleUsers), renderSet(after.responsibleUsers)],
    ];
    for (const [field, oldValue, newValue] of fields) {
        if (oldValue !== newValue) changes.push({ field, oldValue, newValue });
    }
    return changes;
}

function creationChanges(task: Task): TaskHistoryEntry["changes"] {
    const changes: TaskHistoryEntry["changes"] = [];
    if (task.title) changes.push({ field: "title", oldValue: null, newValue: task.title });
    if (task.status) changes.push({ field: "status", oldValue: null, newValue: task.status });
    if (task.content) changes.push({ field: "content", oldValue: null, newValue: task.content });
    const tags = renderSet(task.tags);
    if (tags) changes.push({ field: "tags", oldValue: null, newValue: tags });
    const responsible = renderSet(task.responsibleUsers);
    if (responsible) changes.push({ field: "responsibleUsers", oldValue: null, newValue: responsible });
    return changes;
}

function jsonResponse(data: unknown, status = 200): Response {
    return new Response(data === undefined ? null : JSON.stringify(data), {
        status,
        headers: { "Content-Type": "application/json" },
    });
}

function readFileAsDataUrl(file: File): Promise<string> {
    return new Promise((resolve, reject) => {
        const reader = new FileReader();
        reader.onload = () => resolve(String(reader.result ?? ""));
        reader.onerror = () => reject(reader.error);
        reader.readAsDataURL(file);
    });
}

function ensureTags(names: string[] | undefined) {
    for (const name of names ?? []) {
        const trimmed = name.trim();
        if (trimmed && !store.tags.includes(trimmed)) store.tags.push(trimmed);
    }
}

function paginateTasks(params: URLSearchParams): TaskPage {
    let tasks = [...store.tasks];
    const title = params.get("title");
    const content = params.get("content");
    const status = params.get("status");
    if (title) tasks = tasks.filter((t) => (t.title ?? "").toLowerCase().includes(title.toLowerCase()));
    if (content) tasks = tasks.filter((t) => (t.content ?? "").toLowerCase().includes(content.toLowerCase()));
    if (status) tasks = tasks.filter((t) => (t.status ?? "").toLowerCase() === status.toLowerCase());
    const tags = params.getAll("tags");
    if (tags.length) tasks = tasks.filter((t) => tags.some((tag) => t.tags?.includes(tag)));
    const responsible = params.getAll("responsibleUsers");
    if (responsible.length) tasks = tasks.filter((t) => responsible.some((id) => t.responsibleUsers?.includes(id)));
    const size = Number(params.get("size") ?? 20) || 20;
    const page = Number(params.get("page") ?? 0) || 0;
    return {
        content: tasks.slice(page * size, page * size + size),
        totalElements: tasks.length,
        totalPages: Math.max(1, Math.ceil(tasks.length / size)),
        number: page,
        size,
    };
}

function paginateStrings(values: string[], params: URLSearchParams) {
    const size = Number(params.get("size") ?? 1000) || 1000;
    const page = Number(params.get("page") ?? 0) || 0;
    return {
        content: values.slice(page * size, page * size + size),
        totalElements: values.length,
        totalPages: Math.max(1, Math.ceil(values.length / size)),
        number: page,
        size,
    };
}

function parseJsonBody(bodyText: string): unknown {
    if (!bodyText) return null;
    try {
        return JSON.parse(bodyText);
    } catch {
        return null;
    }
}

async function handleUsers(
    method: string,
    segments: string[],
    bodyText: string,
    form: FormData | null,
): Promise<Response> {
    const [meOrId, sub] = segments;
    if (method === "GET" && segments.length === 0) return jsonResponse(store.users);
    if (method === "GET" && meOrId === "me") {
        const me = store.users.find((u) => u.id === CURRENT_USER_ID);
        return me ? jsonResponse(me) : jsonResponse({ message: "not found" }, 404);
    }
    const user = store.users.find((u) => u.id === meOrId);
    if (!user) return jsonResponse({ message: "user not found" }, 404);
    if (method === "PATCH") {
        const input = (parseJsonBody(bodyText) ?? {}) as { name?: string; picture?: string };
        if (input.name !== undefined) user.name = input.name;
        if (input.picture !== undefined) user.picture = input.picture || undefined;
        saveStore();
        return jsonResponse(user);
    }
    if (method === "DELETE" && sub === "picture") {
        user.picture = undefined;
        saveStore();
        return jsonResponse(user);
    }
    if (method === "DELETE" && segments.length === 1) {
        store.users = store.users.filter((u) => u.id !== user.id);
        for (const task of store.tasks) {
            task.responsibleUsers = task.responsibleUsers?.filter((id) => id !== user.id);
        }
        saveStore();
        return jsonResponse(undefined, 204);
    }
    if (method === "POST" && sub === "picture") {
        const file = form?.get("file");
        if (file instanceof File) user.picture = await readFileAsDataUrl(file);
        saveStore();
        return jsonResponse(user);
    }
    return jsonResponse({ message: "not found" }, 404);
}

async function handleTasks(
    method: string,
    segments: string[],
    params: URLSearchParams,
    bodyText: string,
    form: FormData | null,
): Promise<Response> {
    if (method === "GET" && segments.length === 0) return jsonResponse(paginateTasks(params));

    if (method === "POST" && segments[0] === "create") {
        const input = (parseJsonBody(bodyText) ?? {}) as TaskInput;
        const task: Task = {
            id: crypto.randomUUID(),
            title: input.title ?? "",
            tags: input.tags ?? [],
            status: input.status,
            content: input.content ?? "",
            responsibleUsers: input.responsibleUsers ?? [],
        };
        ensureTags(task.tags);
        store.tasks.push(task);
        recordHistory(task.id, "CREATED", creationChanges(task));
        saveStore();
        return jsonResponse(task);
    }

    const taskId = segments[0];
    const task = store.tasks.find((t) => t.id === taskId);
    const taskHistory = store.history.filter((h) => h.taskId === taskId);

    if (method === "GET" && segments[1] === "history") {
        if (!task && taskHistory.length === 0) return jsonResponse({ message: "task not found" }, 404);
        return jsonResponse([...taskHistory].reverse());
    }
    if (!task) return jsonResponse({ message: "task not found" }, 404);

    if (method === "GET" && segments.length === 1) return jsonResponse(task);

    if (method === "POST" && segments[1] === "copy") {
        const copy: Task = {
            ...structuredClone(task),
            id: crypto.randomUUID(),
        };
        store.tasks.push(copy);
        recordHistory(copy.id, "CREATED", creationChanges(copy));
        for (const attachment of store.attachments.filter((a) => a.taskId === task.id)) {
            const attCopy = { ...attachment, id: crypto.randomUUID(), taskId: copy.id };
            store.attachments.push(attCopy);
            recordHistory(copy.id, "ATTACHMENT_ADDED", [
                { field: "attachment", oldValue: null, newValue: attCopy.originalFilename },
            ]);
        }
        saveStore();
        return jsonResponse(copy);
    }

    if (method === "PATCH" && segments.length === 1) {
        const input = (parseJsonBody(bodyText) ?? {}) as TaskInput;
        const changes = diffChanges(task, input);
        if (input.title !== undefined) task.title = input.title;
        if (input.tags !== undefined) task.tags = input.tags;
        if (input.status !== undefined) task.status = input.status;
        if (input.content !== undefined) task.content = input.content;
        if (input.responsibleUsers !== undefined) task.responsibleUsers = input.responsibleUsers;
        ensureTags(task.tags);
        if (changes.length > 0) recordHistory(task.id, "UPDATED", changes);
        saveStore();
        return jsonResponse(task);
    }

    if (method === "DELETE" && segments.length === 1) {
        recordHistory(task.id, "DELETED", [
            { field: "title", oldValue: task.title ?? null, newValue: null },
            { field: "status", oldValue: task.status ?? null, newValue: null },
            { field: "content", oldValue: task.content ?? null, newValue: null },
        ]);
        store.tasks = store.tasks.filter((t) => t.id !== task.id);
        store.attachments = store.attachments.filter((a) => a.taskId !== task.id);
        saveStore();
        return jsonResponse(undefined, 204);
    }

    if (method === "POST" && segments[1] === "attachments") {
        const file = form?.get("file");
        if (!(file instanceof File)) return jsonResponse({ message: "no file" }, 400);
        const attachment: TaskAttachment = {
            id: crypto.randomUUID(),
            taskId: task.id,
            originalFilename: file.name,
            contentType: file.type,
            fileSize: file.size,
            uploadedBy: CURRENT_USER_ID,
            createdAt: new Date().toISOString(),
            downloadUrl: await readFileAsDataUrl(file),
        };
        store.attachments.push(attachment);
        recordHistory(task.id, "ATTACHMENT_ADDED", [
            { field: "attachment", oldValue: null, newValue: file.name },
        ]);
        saveStore();
        return jsonResponse(attachment);
    }

    if (method === "GET" && segments[1] === "attachments") {
        return jsonResponse(store.attachments.filter((a) => a.taskId === task.id));
    }

    return jsonResponse({ message: "not found" }, 404);
}

function handleStatus(
    method: string,
    segments: string[],
    params: URLSearchParams,
    bodyText: string,
): Response {
    if (method === "GET" && segments.length === 0) return jsonResponse(paginateStrings(store.statuses, params));
    if (method === "POST" && segments[0] === "create") {
        const name = String(parseJsonBody(bodyText) ?? "").trim();
        if (name && !store.statuses.includes(name)) store.statuses.push(name);
        saveStore();
        return jsonResponse(name);
    }
    if (method === "PATCH" && segments[0] === "rename") {
        const renames = (parseJsonBody(bodyText) ?? []) as { oldName: string; newName: string }[];
        for (const { oldName, newName } of renames) {
            const index = store.statuses.findIndex((s) => s.toLowerCase() === oldName.toLowerCase());
            if (index >= 0) store.statuses[index] = newName;
            for (const task of store.tasks) {
                if (task.status?.toLowerCase() === oldName.toLowerCase()) {
                    recordHistory(task.id, "UPDATED", [{ field: "status", oldValue: task.status, newValue: newName }]);
                    task.status = newName;
                }
            }
        }
        saveStore();
        return jsonResponse(store.statuses);
    }
    if (method === "PATCH" && segments[0] === "order") {
        const ordered = (parseJsonBody(bodyText) ?? []) as string[];
        const known = ordered.filter((s) => store.statuses.includes(s));
        store.statuses = [...known, ...store.statuses.filter((s) => !known.includes(s))];
        saveStore();
        return jsonResponse(store.statuses);
    }
    if (method === "DELETE" && segments.length === 1) {
        const name = segments[0];
        const fallback = store.statuses.find((s) => s !== name) ?? "Backlog";
        store.statuses = store.statuses.filter((s) => s !== name);
        if (!store.statuses.includes(fallback)) store.statuses.unshift(fallback);
        for (const task of store.tasks) {
            if (task.status === name) {
                recordHistory(task.id, "UPDATED", [{ field: "status", oldValue: name, newValue: fallback }]);
                task.status = fallback;
            }
        }
        saveStore();
        return jsonResponse(undefined, 204);
    }
    return jsonResponse({ message: "not found" }, 404);
}

function handleTags(method: string, params: URLSearchParams, bodyText: string): Response {
    if (method === "GET") return jsonResponse(paginateStrings(store.tags, params));
    if (method === "POST") {
        const input = (parseJsonBody(bodyText) ?? {}) as { name?: string };
        const name = (input.name ?? "").trim();
        if (name && !store.tags.includes(name)) store.tags.push(name);
        saveStore();
        return jsonResponse({ name });
    }
    return jsonResponse({ message: "not found" }, 404);
}

async function handleApiRequest(
    method: string,
    segments: string[],
    params: URLSearchParams,
    bodyText: string,
    form: FormData | null,
): Promise<Response> {
    const [resource] = segments;
    if (resource === "users") return handleUsers(method, segments.slice(1), bodyText, form);
    if (resource === "tasks") return handleTasks(method, segments.slice(1), params, bodyText, form);
    if (resource === "status") return handleStatus(method, segments.slice(1), params, bodyText);
    if (resource === "tags") return handleTags(method, params, bodyText);
    return jsonResponse({ message: `demo: no route for ${method} /${segments.join("/")}` }, 404);
}

/** Route demo-mode `/api/...` fetches to the mock store; pass everything else through. */
export function installDemoBackend() {
    if (installed || typeof window === "undefined") return;
    installed = true;
    const originalFetch = window.fetch.bind(window);

    window.fetch = async (input: RequestInfo | URL, init?: RequestInit): Promise<Response> => {
        const url =
            typeof input === "string" ? input : input instanceof URL ? input.href : input.url;
        let parsed: URL;
        try {
            parsed = new URL(url, window.location.href);
        } catch {
            return originalFetch(input, init);
        }
        const apiIndex = parsed.pathname.indexOf("/api/");
        if (apiIndex < 0) return originalFetch(input, init);

        const segments = parsed.pathname
            .slice(apiIndex + "/api/".length)
            .split("/")
            .filter(Boolean)
            .map((part) => decodeURIComponent(part));
        const method = (init?.method ?? (input instanceof Request ? input.method : "GET")).toUpperCase();

        let bodyText = "";
        let form: FormData | null = null;
        if (init?.body instanceof FormData) {
            form = init.body;
        } else if (typeof init?.body === "string") {
            bodyText = init.body;
        } else if (input instanceof Request && method !== "GET" && method !== "HEAD") {
            try {
                const clone = input.clone();
                form = await clone.formData().catch(() => null);
                if (!form) bodyText = await input.clone().text().catch(() => "");
            } catch {
                // body already consumed etc. — treat as empty
            }
        }
        return handleApiRequest(method, segments, parsed.searchParams, bodyText, form);
    };
}

/**
 * SSE stand-in for demo mode: refresh when another tab changes the demo
 * data (`storage` events fire only in *other* tabs — the writing tab
 * reloads through its own mutation response as usual).
 */
export function openDemoEventSource(onTasksUpdated: () => void): EventSource {
    const onStorage = (event: StorageEvent) => {
        if (event.key !== STORAGE_KEY) return;
        store = loadStore();
        onTasksUpdated();
    };
    window.addEventListener("storage", onStorage);
    return {
        close() {
            window.removeEventListener("storage", onStorage);
        },
        addEventListener() {},
        removeEventListener() {},
    } as unknown as EventSource;
}
