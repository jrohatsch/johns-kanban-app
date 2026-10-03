<script lang="ts">
    import { onMount } from "svelte";
    import { dndzone } from "svelte-dnd-action";
    import {
        DEFAULT_API_BASE_URL,
        createTask,
        getAvailableTags,
        getTasks,
        normalizeStatus,
        updateTask,
        type Task,
    } from "$lib/api";
    import "../app.css";
    import TagFilter from "../components/TagFilter.svelte";
    import TaskSearch from "../components/TaskSearch.svelte";

    type ColumnKey = "Backlog" | "InProgress" | "Done";
    type ColumnMap = Record<
        ColumnKey,
        { id: ColumnKey; name: string; items: Task[] }
    >;

    let searchQuery = "";
    let selectedTags: string[] = [];
    let availableTags: string[] = [];
    let serverUrl = DEFAULT_API_BASE_URL;

    $: if (selectedTags !== undefined) {
        void loadTasks();
    }

    let columns: ColumnMap = {
        Backlog: { id: "Backlog", name: "Backlog", items: [] },
        InProgress: { id: "InProgress", name: "In Progress", items: [] },
        Done: { id: "Done", name: "Done", items: [] },
    };

    onMount(async () => {
        await loadAvailableTags();
        await loadTasks();
    });

    function inferTitle(task: Task): string {
        if (task.title && task.title.trim()) {
            return task.title.trim();
        }

        const html = task.content ?? "";
        const heading = html.match(/^#{1,6}\s+(.+)$/m);
        return heading ? heading[1].trim() : "Untitled task";
    }

    function openTaskInSeparateTab(task: Task) {
        const url = `/task/${encodeURIComponent(task.id)}`;
        window.open(url, "_blank", "noopener,noreferrer");
    }

    function buildTaskPayload(task: Task) {
        return {
            title: task.title ?? "",
            tags: task.tags ?? [],
            status: normalizeStatus(task.status),
            content: task.content ?? "",
        };
    }

    async function createNewTask(columnName: string) {
        const taskToCreate = {
            title: "",
            tags: ["New"],
            status: columnName,
            content: "# New task\n\nAdd details here.",
        };

        try {
            const created = await createTask(serverUrl, taskToCreate);
            applyTaskUpdateToUI(created);
            await loadAvailableTags();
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

    async function searchTasksByTerm(
        term: string,
        tags: string[],
    ): Promise<Task[]> {
        const trimmedTerm = term.trim();
        const normalizedTags = tags.map((tag) => tag.trim()).filter(Boolean);

        if (!trimmedTerm && normalizedTags.length === 0) {
            return getTasks(serverUrl, { size: 1000 });
        }

        const tagFilter =
            normalizedTags.length > 0 ? { tags: normalizedTags } : {};

        if (!trimmedTerm) {
            return getTasks(serverUrl, { size: 1000, ...tagFilter });
        }

        const [titleMatches, contentMatches] = await Promise.all([
            getTasks(serverUrl, {
                title: trimmedTerm,
                size: 1000,
                ...tagFilter,
            }),
            getTasks(serverUrl, {
                content: trimmedTerm,
                size: 1000,
                ...tagFilter,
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
            const tasks = await searchTasksByTerm(searchQuery, selectedTags);
            distributeTasks(tasks);
        } catch (error) {
            console.error("Error loading tasks:", error);
        }
    }

    function distributeTasks(taskList: Task[]) {
        columns = {
            Backlog: { ...columns.Backlog, items: [] },
            InProgress: { ...columns.InProgress, items: [] },
            Done: { ...columns.Done, items: [] },
        };

        for (const task of taskList) {
            const status = normalizeStatus(task.status);
            task.status = status;

            if (status in columns) {
                columns[status as ColumnKey].items.push(task);
            }
        }
    }

    function applyTaskUpdateToUI(task: Task) {
        for (const key of Object.keys(columns) as ColumnKey[]) {
            columns[key].items = columns[key].items.filter(
                (item) => item.id !== task.id,
            );
        }

        const status = normalizeStatus(task.status);
        task.status = status;

        if (status in columns) {
            columns[status].items.push(task);
        }

        columns = { ...columns };
    }

    function handleDndConsider(columnId: ColumnKey, event: CustomEvent) {
        columns[columnId].items = event.detail.items;
    }

    async function handleDndFinalize(columnId: ColumnKey, event: CustomEvent) {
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

    const handleConsider = (columnId: ColumnKey) => (event: CustomEvent) =>
        handleDndConsider(columnId, event);
    const handleFinalize = (columnId: ColumnKey) => (event: CustomEvent) =>
        handleDndFinalize(columnId, event);
</script>

<main class="app">
    <header class="app-header">
        <h1>John's Kanban Board</h1>
    </header>

    <div class="board-layout">
        <TagFilter bind:serverUrl={serverUrl} bind:selectedTags={selectedTags} />
     
        
        <div class="content-panel">
            <TaskSearch
                bind:value={searchQuery}
                on:search={() => void loadTasks()}
            />

            <div class="board">
                {#each Object.keys(columns) as colKey}
                    {@const column = columns[colKey as ColumnKey]}
                    <div class="column">
                        <h2>
                            {column.name}
                            <span class="counter">{column.items.length}</span>
                            <button
                                class="btn-create"
                                type="button"
                                on:click={() => createNewTask(column.name)}
                            >
                                +
                            </button>
                        </h2>

                        <div
                            class="dropzone"
                            use:dndzone={{
                                items: column.items,
                                flipDurationMs: 200,
                                type: "tasks",
                            }}
                            on:consider={handleConsider(colKey as ColumnKey)}
                            on:finalize={handleFinalize(colKey as ColumnKey)}
                        >
                            {#each column.items as item (item.id)}
                                <button
                                    class="card"
                                    type="button"
                                    on:click={() => openTaskInSeparateTab(item)}
                                >
                                    <h4>{inferTitle(item)}</h4>

                                    {#if item.tags && item.tags.length > 0}
                                        <div class="card-tags">
                                            {#each item.tags as tag}
                                                <span class="tag-badge"
                                                    >{tag}</span
                                                >
                                            {/each}
                                        </div>
                                    {/if}
                                </button>
                            {/each}
                        </div>
                    </div>
                {/each}
            </div>
        </div>
    </div>

</main>
