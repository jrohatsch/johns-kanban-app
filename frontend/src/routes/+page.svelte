<script lang="ts">
    import { onDestroy, onMount } from "svelte";
    import { dndzone } from "svelte-dnd-action";
    import {
        BACKEND_API_URL,
        copyTask,
        createStatus,
        createTask,
        deleteStatus,
        deleteTask,
        getAvailableTags,
        getCurrentUser,
        getStatuses,
        getTasks,
        getUsers,
        normalizeStatus,
        openTasksEventSource,
        renameStatuses,
        reorderStatuses,
        updateTask,
        type Task,
        type UserAccount,
    } from "$lib/api";
    import "../app.css";
    import TagFilter from "../components/TagFilter.svelte";
    import ResponsibleUserFilter from "../components/ResponsibleUserFilter.svelte";
    import TaskSearch from "../components/TaskSearch.svelte";
    import { goto } from "$app/navigation";
    import { base } from "$lib/paths";
    import { initializeAuth, keycloak } from "$lib/auth";

    type Column = { id: string; name: string; items: Task[] };
    type ColumnMap = Record<string, Column>;

    let searchQuery = "";
    let selectedTags: string[] = [];
    let availableTags: string[] = [];
    let availableUsers: UserAccount[] = [];
    let serverUrl = BACKEND_API_URL;
    let columnEditMode = false;
    let editingColumn: string | null = null;
    let renameDrafts: Record<string, string> = {};
    let pendingColumnDeletions = new Set<string>();
    let pendingUnsavedColumns = new Set<string>();
    let selectedResponsibleUserIds: string[] = [];

    $: if (selectedTags !== undefined) {
        void loadTasks();
    }

    $: if (selectedResponsibleUserIds !== undefined) {
        void loadTasks();
    }

    let columns: ColumnMap = {};
    let tasksEventSource: EventSource | null = null;

    onMount(async () => {
        await initializeAuth();
        if (!keycloak.authenticated) {
            await goto(`${base}/login`);
            return;
        }
        await ensureCurrentUser();
        await loadAvailableTags();
        await loadAvailableUsers();
        await loadStatuses();
        await loadTasks();

        tasksEventSource = openTasksEventSource(serverUrl, () => {
            void loadStatuses();
            void loadTasks();
            void loadAvailableTags();
            void loadAvailableUsers();
        });
    });

    onDestroy(() => {
        tasksEventSource?.close();
    });

    function inferTitle(task: Task): string {
        if (task.title && task.title.trim()) {
            return task.title.trim();
        }

        const html = task.content ?? "";
        const heading = html.match(/^#{1,6}\s+(.+)$/m);
        return heading ? heading[1].trim() : "Untitled task";
    }

    function openTask(task: Task) {
        goto(`${base}/task/${encodeURIComponent(task.id)}`);
    }

    function openTaskFromCard(task: Task, event: KeyboardEvent) {
        if (event.target !== event.currentTarget) return;
        if (event.key === "Enter" || event.key === " ") {
            event.preventDefault();
            openTask(task);
        }
    }

    async function handleCopyTask(task: Task) {
        try {
            await copyTask(serverUrl, task.id);
            await loadTasks();
        } catch (error) {
            console.error("Error copying task:", error);
        }
    }

    async function handleDeleteTask(task: Task) {
        if (!window.confirm(`Delete "${inferTitle(task)}"? This cannot be undone.`)) return;
        try {
            await deleteTask(serverUrl, task.id);
            await loadTasks();
        } catch (error) {
            console.error("Error deleting task:", error);
        }
    }

    function buildTaskPayload(task: Task) {
        return {
            title: task.title ?? "",
            tags: task.tags ?? [],
            status: normalizeStatus(task.status),
            content: task.content ?? "",
            responsibleUsers: task.responsibleUsers ?? [],
        };
    }

    async function createNewTask(columnName: string) {
        const taskToCreate = {
            title: "",
            tags: ["New"],
            status: columnName,
            content: "# New task\n\nAdd details here.",
            responsibleUsers: [],
        };

        try {
            const created = await createTask(serverUrl, taskToCreate);
            openTask(created);
        } catch (error) {
            console.error("Error creating task:", error);
        }
    }

    async function loadAvailableTags() {
        try {
            const tags = await getAvailableTags(serverUrl, 0, 1000);
            availableTags = tags
                .map((tag) => tag.trim())
                .filter(Boolean)
                .sort((left, right) => left.localeCompare(right));
        } catch (error) {
            console.error("Error loading tags:", error);
            availableTags = [];
        }
    }

    async function ensureCurrentUser() {
        // GET /users/me provisions newly registered Keycloak users in the
        // backend database on first call. Without this, a just-registered
        // user only appears in responsible-user lists after visiting their
        // profile page.
        try {
            await getCurrentUser(serverUrl);
        } catch (error) {
            console.error("Error provisioning current user:", error);
        }
    }

    async function loadAvailableUsers() {
        try {
            availableUsers = await getUsers(serverUrl);
        } catch (error) {
            console.error("Error loading users:", error);
            availableUsers = [];
        }
    }

    function getResponsibleUsers(task: Task): UserAccount[] {
        const byId = new Map(availableUsers.map((user) => [user.id, user]));
        return (task.responsibleUsers ?? [])
            .slice(0, 3)
            .map((id) => byId.get(id))
            .filter((user): user is UserAccount => user !== undefined);
    }

    async function loadStatuses() {
        try {
            const statuses = await getStatuses(serverUrl, 0, 1000);
            const existingColumns = { ...columns };
            const backendStatuses = Array.from(
                new Set(
                    statuses
                        .map((status) => normalizeStatus(status))
                        .filter((status) => status && status.trim()),
                ),
            );

            const nextColumns: ColumnMap = {};

            for (const status of backendStatuses) {
                nextColumns[status] = {
                    id: status,
                    name: status,
                    items: existingColumns[status]?.items ?? [],
                };
            }

            for (const [key, column] of Object.entries(existingColumns)) {
                if (!(key in nextColumns)) {
                    nextColumns[key] = { ...column };
                }
            }

            columns = nextColumns;
        } catch (error) {
            console.error("Error loading statuses:", error);
            columns = {};
        }
    }

    async function searchTasksByTerm(
        term: string,
        tags: string[],
        responsibleUserIds: string[] = [],
    ): Promise<Task[]> {
        const trimmedTerm = term.trim();
        const normalizedTags = tags.map((tag) => tag.trim()).filter(Boolean);
        const normalizedResponsibleUsers = responsibleUserIds
            .map((id) => id.trim())
            .filter(Boolean);

        if (!trimmedTerm && normalizedTags.length === 0 && normalizedResponsibleUsers.length === 0) {
            return getTasks(serverUrl, { size: 1000 });
        }

        const filters = {
            ...(normalizedTags.length > 0 ? { tags: normalizedTags } : {}),
            ...(normalizedResponsibleUsers.length > 0
                ? { responsibleUsers: normalizedResponsibleUsers }
                : {}),
        };

        if (!trimmedTerm) {
            return getTasks(serverUrl, { size: 1000, ...filters });
        }

        const [titleMatches, contentMatches] = await Promise.all([
            getTasks(serverUrl, {
                title: trimmedTerm,
                size: 1000,
                ...filters,
            }),
            getTasks(serverUrl, {
                content: trimmedTerm,
                size: 1000,
                ...filters,
            }),
        ]);

        const mergedTasks = new Map<string, Task>();

        for (const task of [...titleMatches, ...contentMatches]) {
            if (task.id) {
                mergedTasks.set(task.id, task);
            }
        }

        return Array.from(mergedTasks.values());
    }

    async function loadTasks() {
        try {
            const tasks = await searchTasksByTerm(searchQuery, selectedTags, selectedResponsibleUserIds);
            distributeTasks(tasks);
        } catch (error) {
            console.error("Error loading tasks:", error);
        }
    }

    function distributeTasks(taskList: Task[]) {
        const nextColumns: ColumnMap = {};

        for (const [columnId, column] of Object.entries(columns)) {
            nextColumns[columnId] = { ...column, items: [] };
        }

        for (const task of taskList) {
            const status = normalizeStatus(task.status);
            task.status = status;

            if (status in nextColumns) {
                nextColumns[status].items.push(task);
                continue;
            }

            nextColumns[status] = {
                id: status,
                name: status,
                items: [task],
            };
        }

        columns = nextColumns;
    }

    function applyTaskUpdateToUI(task: Task) {
        for (const key of Object.keys(columns)) {
            columns[key].items = columns[key].items.filter(
                (item) => item.id !== task.id,
            );
        }

        const status = normalizeStatus(task.status);
        task.status = status;

        if (!(status in columns)) {
            columns[status] = {
                id: status,
                name: status,
                items: [],
            };
        }

        columns[status].items.push(task);
        columns = { ...columns };
    }

    async function persistPendingColumnDeletions() {
        if (pendingColumnDeletions.size === 0) {
            return;
        }

        const deletions = Array.from(pendingColumnDeletions);
        pendingColumnDeletions.clear();

        for (const columnId of deletions) {
            try {
                await deleteStatus(serverUrl, columnId);
            } catch (error) {
                console.error("Error deleting status:", error);
                pendingColumnDeletions.add(columnId);
            }
        }

        await loadStatuses();
        await loadTasks();
    }

    function discardUnsavedColumns() {
        if (pendingUnsavedColumns.size === 0) {
            return;
        }

        const nextColumns: ColumnMap = {};

        for (const [key, column] of Object.entries(columns)) {
            if (!pendingUnsavedColumns.has(key)) {
                nextColumns[key] = column;
            }
        }

        columns = nextColumns;
        pendingUnsavedColumns.clear();
    }

    async function persistStatusChanges() {
        const draftEntries = Object.entries(renameDrafts)
            .map(([key, value]) => [key, (value ?? "").trim()] as const)
            .filter(([, draft]) => draft.length > 0);

        if (draftEntries.length === 0 && pendingUnsavedColumns.size === 0) {
            return;
        }

        const renamePayload: Array<{ oldName: string; newName: string }> = [];
        const workingColumns: ColumnMap = {};
        const createdNames = new Map<string, string>();

        for (const [key, column] of Object.entries(columns)) {
            workingColumns[key] = { ...column };
        }

        for (const [key, draft] of draftEntries) {
            const currentColumn = workingColumns[key];
            if (!currentColumn) {
                continue;
            }

            if (pendingUnsavedColumns.has(key)) {
                const createdStatus = await createStatus(serverUrl, draft);
                const finalName =
                    normalizeStatus(createdStatus).trim() || draft;
                const renamedColumn = {
                    ...currentColumn,
                    id: finalName,
                    name: finalName,
                };

                delete workingColumns[key];
                workingColumns[finalName] = renamedColumn;
                createdNames.set(key, finalName);
                pendingUnsavedColumns.delete(key);
                continue;
            }

            if (draft !== currentColumn.name) {
                renamePayload.push({ oldName: key, newName: draft });
                delete workingColumns[key];
                workingColumns[draft] = {
                    ...currentColumn,
                    id: draft,
                    name: draft,
                };
            }
        }

        if (renamePayload.length > 0) {
            await renameStatuses(serverUrl, renamePayload);
        }

        columns = workingColumns;
        renameDrafts = Object.fromEntries(
            Object.entries(columns).map(([key, column]) => [key, column.name]),
        );

        await reorderStatuses(serverUrl, Object.keys(columns));
        await loadStatuses();
        await loadTasks();
    }

    async function toggleColumnEditMode() {
        const nextValue = !columnEditMode;

        if (nextValue) {
            for (const [key, column] of Object.entries(columns)) {
                renameDrafts[key] = column.name;
            }
            editingColumn = null;
        } else {
            if (pendingColumnDeletions.size > 0) {
                await persistPendingColumnDeletions();
            }

            await persistStatusChanges();
            discardUnsavedColumns();
            renameDrafts = {};
            editingColumn = null;
        }

        columnEditMode = nextValue;
    }

    async function addColumn() {
        let newColumnId = "New Column";
        let suffix = 2;

        while (Object.prototype.hasOwnProperty.call(columns, newColumnId)) {
            newColumnId = `New Column ${suffix}`;
            suffix += 1;
        }

        columns = {
            ...columns,
            [newColumnId]: {
                id: newColumnId,
                name: newColumnId,
                items: [],
            },
        };

        pendingUnsavedColumns.add(newColumnId);
        editingColumn = newColumnId;
        renameDrafts[newColumnId] = newColumnId;
    }

    function removeColumn(columnId: string) {
        if ((columns[columnId]?.items?.length ?? 0) > 0) {
            return;
        }

        const nextColumns: ColumnMap = {};

        for (const [key, column] of Object.entries(columns)) {
            if (key !== columnId) {
                nextColumns[key] = column;
            }
        }

        columns = nextColumns;
        pendingColumnDeletions.add(columnId);

        if (editingColumn === columnId) {
            editingColumn = null;
        }
        delete renameDrafts[columnId];
    }

    function startColumnRename(columnId: string) {
        editingColumn = columnId;
        renameDrafts[columnId] = columns[columnId]?.name ?? columnId;
    }

    function cancelColumnRename() {
        editingColumn = null;
        renameDrafts = {};
    }

    async function saveColumnRename(columnId: string) {
        const draft = (renameDrafts[columnId] ?? "").trim();
        if (!draft) {
            return;
        }

        const currentName = columns[columnId]?.name ?? columnId;
        if (draft === currentName) {
            editingColumn = null;
            return;
        }

        const hasDuplicate = Object.entries(columns).some(
            ([key, column]) =>
                key !== columnId && normalizeStatus(column.name) === draft,
        );

        if (hasDuplicate) {
            return;
        }

        try {
            await renameStatuses(serverUrl, [
                { oldName: columnId, newName: draft },
            ]);

            const nextColumns: ColumnMap = {};
            for (const [key, column] of Object.entries(columns)) {
                if (key === columnId) {
                    nextColumns[draft] = {
                        ...column,
                        id: draft,
                        name: draft,
                        items: column.items,
                    };
                    continue;
                }
                nextColumns[key] = column;
            }

            columns = nextColumns;
            renameDrafts = Object.fromEntries(
                Object.entries(columns).map(([key, column]) => [
                    key,
                    column.name,
                ]),
            );
            editingColumn = null;
            await loadStatuses();
            await loadTasks();
        } catch (error) {
            console.error("Error renaming status:", error);
        }
    }

    async function moveColumnIndex(columnId: string, direction: number) {
        const orderedColumnIds = Object.keys(columns);
        const currentIndex = orderedColumnIds.indexOf(columnId);
        if (currentIndex === -1) {
            return;
        }

        const nextIndex = currentIndex + direction;
        if (nextIndex < 0 || nextIndex >= orderedColumnIds.length) {
            return;
        }

        const reorderedColumnIds = [...orderedColumnIds];
        const [movedColumnId] = reorderedColumnIds.splice(currentIndex, 1);
        reorderedColumnIds.splice(nextIndex, 0, movedColumnId);

        const nextColumns: ColumnMap = {};
        const nextDrafts: Record<string, string> = {};
        for (const id of reorderedColumnIds) {
            nextColumns[id] = columns[id];
            nextDrafts[id] = renameDrafts[id] ?? columns[id]?.name ?? id;
        }

        columns = nextColumns;
        renameDrafts = nextDrafts;

        try {
            await reorderStatuses(serverUrl, reorderedColumnIds);
            await loadStatuses();
            await loadTasks();
        } catch (error) {
            console.error("Error reordering statuses:", error);
        }
    }

    function handleDndConsider(columnId: string, event: CustomEvent) {
        columns[columnId].items = event.detail.items;
    }

    async function handleDndFinalize(columnId: string, event: CustomEvent) {
        columns[columnId].items = event.detail.items;
        columns = { ...columns };

        const task = columns[columnId].items.find(
            (item) => item.id === event.detail.info.id,
        );

        if (!task) return;

        const updatedTask: Task = {
            ...task,
            status: normalizeStatus(columnId),
        };

        try {
            await updateTask(
                serverUrl,
                updatedTask.id,
                buildTaskPayload(updatedTask),
            );
        } catch (error) {
            console.error("Error updating task status:", error);
            await loadTasks();
        }
    }

    const handleConsider = (columnId: string) => (event: CustomEvent) =>
        handleDndConsider(columnId, event);
    const handleFinalize = (columnId: string) => (event: CustomEvent) =>
        handleDndFinalize(columnId, event);
</script>

<main class="app">
    <header class="app-header">
        <h1 class="app-title">John's Kanban</h1>

        <div class="header-actions">
            <a class="header-profile-link" href="{base}/user" title="User profile">
                Profile
            </a>
            <button
                type="button"
                class:active={columnEditMode}
                class="header-edit-button"
                aria-label={columnEditMode
                    ? "Finish editing board"
                    : "Edit board"}
                title={columnEditMode ? "Finish editing board" : "Edit board"}
                on:click={toggleColumnEditMode}
            >
                {columnEditMode ? "✓" : "⚙"}
            </button>
        </div>
    </header>

    <div class="board-layout">
        <div class="left-column">
            <aside class="board-controls">
                <button
                    class="btn-create"
                    type="button"
                    on:click={() => createNewTask("Backlog")}
                >
                    Add new Task
                </button>
                {#if columnEditMode}
                    <button
                        type="button"
                        class="btn-small btn-column-add"
                        on:click={addColumn}
                    >
                        Add Column
                    </button>
                {/if}
            </aside>

            <TagFilter bind:serverUrl bind:selectedTags bind:availableTags />
            <ResponsibleUserFilter
                bind:serverUrl
                bind:selectedUserIds={selectedResponsibleUserIds}
                bind:availableUsers
            />
        </div>

        <div class="content-panel">
            <TaskSearch
                bind:value={searchQuery}
                on:search={() => void loadTasks()}
            />

            <div class="board">
                {#each Object.keys(columns) as colKey}
                    {@const column = columns[colKey]}
                    <div class="column">
                        <div class="column-header">
                            {#if columnEditMode}
                                <div class="column-title-editor">
                                    <input
                                        class="column-name-input"
                                        bind:value={renameDrafts[colKey]}
                                        aria-label={`Rename ${column.name}`}
                                    />
                                </div>
                            {:else}
                                <h2>
                                    {column.name}
                                    <span class="counter">
                                        {column.items.length}
                                    </span>
                                </h2>
                            {/if}

                            {#if columnEditMode}
                                <div class="column-actions column-edit-actions">
                                    <button
                                        type="button"
                                        class="btn-small btn-order-down"
                                        on:click={() =>
                                            moveColumnIndex(colKey, -1)}
                                        aria-label={`Decrease index for ${column.name}`}
                                    >
                                        ←
                                    </button>
                                    <button
                                        type="button"
                                        class="btn-small btn-order-up"
                                        on:click={() =>
                                            moveColumnIndex(colKey, 1)}
                                        aria-label={`Increase index for ${column.name}`}
                                    >
                                        →
                                    </button>
                                    {#if column.items.length === 0}
                                        <button
                                            type="button"
                                            class="btn-small btn-column-remove"
                                            on:click={() =>
                                                removeColumn(colKey)}
                                        >
                                            Remove
                                        </button>
                                    {/if}
                                </div>
                            {/if}
                        </div>

                        <div
                            class="dropzone"
                            use:dndzone={{
                                items: column.items,
                                flipDurationMs: 200,
                                type: "tasks",
                            }}
                            on:consider={handleConsider(colKey)}
                            on:finalize={handleFinalize(colKey)}
                        >
                            {#each column.items as item (item.id)}
                                <div
                                    class="card"
                                    role="button"
                                    tabindex="0"
                                    title="Open task"
                                    on:click={() => openTask(item)}
                                    on:keydown={(event) => openTaskFromCard(item, event)}
                                >
                                    <h4>{inferTitle(item)}</h4>

                                    {#if item.tags && item.tags.length > 0}
                                        <div class="card-tags">
                                            {#each item.tags as tag}
                                                <span class="tag-badge">
                                                    {tag}
                                                </span>
                                            {/each}
                                        </div>
                                    {/if}

                                    {#if getResponsibleUsers(item).length > 0}
                                        <div
                                            class="card-responsible-users"
                                            aria-label="Responsible users"
                                        >
                                            {#each getResponsibleUsers(item) as user}
                                                {#if user.picture}
                                                    <img
                                                        class="card-responsible-avatar"
                                                        src={user.picture}
                                                        alt={user.name}
                                                        title={user.name}
                                                    />
                                                {:else}
                                                    <span
                                                        class="card-responsible-avatar card-responsible-avatar-placeholder"
                                                        title={user.name}
                                                        aria-label={user.name}
                                                    >
                                                        {user.name
                                                            .trim()
                                                            .charAt(0)
                                                            .toUpperCase() ||
                                                            "?"}
                                                    </span>
                                                {/if}
                                            {/each}
                                        </div>
                                    {/if}

                                    {#if columnEditMode}
                                        <div class="card-actions">
                                            <button
                                                type="button"
                                                class="card-action-btn"
                                                title="Copy task (including attachments)"
                                                aria-label={`Copy task ${inferTitle(item)}`}
                                                on:pointerdown|stopPropagation
                                                on:click|stopPropagation={() => void handleCopyTask(item)}
                                            >
                                                Copy
                                            </button>
                                            <button
                                                type="button"
                                                class="card-action-btn card-action-delete"
                                                title="Delete task"
                                                aria-label={`Delete task ${inferTitle(item)}`}
                                                on:pointerdown|stopPropagation
                                                on:click|stopPropagation={() => void handleDeleteTask(item)}
                                            >
                                                Delete
                                            </button>
                                        </div>
                                    {/if}
                                </div>
                            {/each}
                        </div>
                    </div>
                {/each}
            </div>
        </div>
    </div>
</main>
