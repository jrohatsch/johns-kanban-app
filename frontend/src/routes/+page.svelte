<script lang="ts">
    import { onMount } from "svelte";
    import { dndzone } from "svelte-dnd-action";
    import { marked } from "marked";
    import TurndownService from "turndown";
    import {
        DEFAULT_API_BASE_URL,
        createTask,
        getTasks,
        normalizeStatus,
        updateTask,
        type Task,
    } from "$lib/api";
    import "../app.css";

    type ColumnKey = "Backlog" | "InProgress" | "Done";
    type ColumnMap = Record<ColumnKey, { id: ColumnKey; name: string; items: Task[] }>;

    let isSyncing = false;
    let selectedTask: Task | null = null;
    let editorHtmlContent = "";

    const turndownService = new TurndownService();
    let serverUrl = DEFAULT_API_BASE_URL;

    let columns: ColumnMap = {
        Backlog: { id: "Backlog", name: "Backlog", items: [] },
        InProgress: { id: "InProgress", name: "In Progress", items: [] },
        Done: { id: "Done", name: "Done", items: [] },
    };

    onMount(async () => {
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

    function openEditor(task: Task) {
        selectedTask = { ...task };
        editorHtmlContent = marked.parse(task.content || "") as string;
    }

    function buildTaskPayload(task: Task) {
        return {
            title: task.title ?? "",
            tags: task.tags ?? [],
            status: normalizeStatus(task.status),
            content: task.content ?? "",
        };
    }

    async function saveTaskEdits() {
        if (!selectedTask) return;

        const updatedTask: Task = {
            ...selectedTask,
            content: turndownService.turndown(editorHtmlContent),
            title: (selectedTask.title ?? "").trim() || inferTitle(selectedTask),
            status: normalizeStatus(selectedTask.status),
        };

        try {
            const savedTask = await updateTask(serverUrl, updatedTask.id, buildTaskPayload(updatedTask));
            applyTaskUpdateToUI(savedTask);
            selectedTask = null;
        } catch (error) {
            console.error("Error updating task:", error);
            await loadTasks();
        }
    }

    async function createNewTask() {
        const taskToCreate = {
            title: "",
            tags: ["New"],
            status: "Backlog",
            content: "# New task\n\nAdd details here.",
        };

        try {
            const created = await createTask(serverUrl, taskToCreate);
            applyTaskUpdateToUI(created);
            openEditor(created);
        } catch (error) {
            console.error("Error creating task:", error);
        }
    }

    async function loadTasks() {
        isSyncing = true;

        try {
            const tasks = await getTasks(serverUrl);
            console.log("TASKS");
            console.log(tasks);
            distributeTasks(tasks);
        } catch (error) {
            console.error("Error loading tasks:", error);
        } finally {
            isSyncing = false;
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
            columns[key].items = columns[key].items.filter((item) => item.id !== task.id);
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
            await updateTask(serverUrl, updatedTask.id, buildTaskPayload(updatedTask));
        } catch (error) {
            console.error("Error updating task status:", error);
            await loadTasks();
        }
    }

    const handleConsider = (columnId: ColumnKey) => (event: CustomEvent) =>
        handleDndConsider(columnId, event);
    const handleFinalize = (columnId: ColumnKey) => (event: CustomEvent) =>
        handleDndFinalize(columnId, event);

    function execCmd(command: string, value: string = "") {
        document.execCommand(command, false, value);
    }
</script>

<main class="app">
    <header class="app-header">
        <div class="title-zone">
            <h1>Kanban Board</h1>
        </div>
        <button class="btn-create" type="button" on:click={createNewTask}>
            Create task
        </button>
    </header>

    <div class="board">
        {#each Object.keys(columns) as colKey}
            {@const column = columns[colKey as ColumnKey]}
            <div class="column">
                <h2>
                    {column.name}
                    <span class="counter">{column.items.length}</span>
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
                        <button class="card" type="button" on:click={() => openEditor(item)}>
                            <h4>{inferTitle(item)}</h4>

                            {#if item.tags && item.tags.length > 0}
                                <div class="card-tags">
                                    {#each item.tags as tag}
                                        <span class="tag-badge">{tag}</span>
                                    {/each}
                                </div>
                            {/if}
                        </button>
                    {/each}
                </div>
            </div>
        {/each}
    </div>

    {#if selectedTask}
        <div
            class="modal-backdrop"
            on:click={() => (selectedTask = null)}
            role="button"
            tabindex="-1"
            on:keydown={(event) => {
                if (event.key === "Escape") {
                    selectedTask = null;
                }
            }}
        >
            <div class="modal-content" on:click|stopPropagation role="dialog" aria-modal="true">
                <header class="modal-header">
                    <input
                        type="text"
                        class="edit-title"
                        bind:value={selectedTask.title}
                        placeholder="Task title"
                    />
                    <span class="task-id-badge">{selectedTask.id}</span>
                </header>

                <div class="toolbar">
                    <button on:click={() => execCmd("bold")}><b>B</b></button>
                    <button on:click={() => execCmd("italic")}><i>I</i></button>
                    <button on:click={() => execCmd("formatBlock", "<h1>")}>H1</button>
                    <button on:click={() => execCmd("formatBlock", "<h2>")}>H2</button>
                    <button on:click={() => execCmd("formatBlock", "<h3>")}>H3</button>
                    <button on:click={() => execCmd("insertUnorderedList")}>List</button>
                    <button on:click={() => execCmd("insertOrderedList")}>1. List</button>
                </div>

                <div class="editor-workspace">
                    <div class="editor-pane">
                        <label for="rich-editor">Document Content</label>
                        <div
                            id="rich-editor"
                            class="wysiwyg-contenteditable"
                            contenteditable="true"
                            bind:innerHTML={editorHtmlContent}
                        ></div>
                    </div>
                </div>

                <footer class="modal-actions">
                    <button class="btn-cancel" on:click={() => (selectedTask = null)}>Cancel</button>
                    <button class="btn-save" on:click={saveTaskEdits}>Save Changes</button>
                </footer>
            </div>
        </div>
    {/if}
</main>
