<script lang="ts">
    import { onMount } from "svelte";
    import { dndzone } from "svelte-dnd-action";
    import { marked } from "marked";
    import TurndownService from "turndown";
    import { DEFAULT_API_BASE_URL, getTasks, createTask, updateTask, type BoardTask } from "$lib/api";
    import "../app.css";

    let isSyncing = false;
    let newTaskTitle = "";
    let newTaskContent = "";
    let selectedTask: BoardTask | null = null;
    let editorHtmlContent = "";

    const turndownService = new TurndownService();
    const apiBaseUrl = DEFAULT_API_BASE_URL;

    let columns = {
        ToDo: { id: "ToDo", name: "To Do", items: [] as BoardTask[] },
        InProgress: { id: "InProgress", name: "In Progress", items: [] as BoardTask[] },
        Done: { id: "Done", name: "Done", items: [] as BoardTask[] },
    };

    let serverUrl = apiBaseUrl;
    let localOnly = false;

    onMount(async () => {
        await loadTasks();
    });

    async function openEditor(item: BoardTask) {
        selectedTask = { ...item };
        editorHtmlContent = marked.parse(selectedTask.markdown_content || "") as string;
    }

    async function saveTaskEdits() {
        if (!selectedTask) return;
        try {
            selectedTask.markdown_content =
                turndownService.turndown(editorHtmlContent);

            const saved = await updateTask(serverUrl, selectedTask);
            applyTaskUpdateToUI(saved);
            selectedTask = null;
        } catch (e) {
            console.error("Error saving edits:", e);
        }
    }

    async function loadTasks() {
        try {
            const tasks = await getTasks(serverUrl);
            distributeTasks(tasks);
        } catch (e) {
            console.error("Error loading tasks:", e);
        }
    }

    function distributeTasks(taskList: BoardTask[]) {
        columns.ToDo.items = [];
        columns.InProgress.items = [];
        columns.Done.items = [];

        taskList.forEach((task) => {
            const normalizedStatus =
                typeof task.frontmatter.status === "object"
                    ? Object.keys(task.frontmatter.status)[0]
                    : task.frontmatter.status;

            if (columns[normalizedStatus]) {
                task.frontmatter.status = normalizedStatus;
                columns[normalizedStatus].items.push(task);
            }
        });

        columns = { ...columns };
    }

    function applyTaskUpdateToUI(task: BoardTask) {
        Object.keys(columns).forEach((key) => {
            columns[key].items = columns[key].items.filter(
                (item) => item.id !== task.id,
            );
        });

        const status = task.frontmatter.status;
        if (columns[status]) {
            columns[status].items.push(task);
        }
        columns = { ...columns };
    }

    async function createTaskEntry() {
        if (!newTaskTitle.trim()) return;

        const task: BoardTask = {
            id: `task-${Date.now()}`,
            frontmatter: {
                title: newTaskTitle,
                status: "ToDo",
                tags: ["New"],
            },
            markdown_content: newTaskContent,
        };

        try {
            const created = await createTask(serverUrl, task);
            applyTaskUpdateToUI(created);
            newTaskTitle = "";
            newTaskContent = "";
        } catch (e) {
            console.error("Error creating task:", e);
        }
    }

    async function manuallySync() {
        isSyncing = true;
        try {
            await loadTasks();
        } catch (e) {
            console.error(e);
        } finally {
            isSyncing = false;
        }
    }

    function handleDndConsider(columnId: string, e: CustomEvent) {
        columns[columnId].items = e.detail.items;
    }

    async function handleDndFinalize(columnId: string, e: CustomEvent) {
        columns[columnId].items = e.detail.items;
        columns = { ...columns };

        const triggeredId = e.detail.info.id;
        const task = columns[columnId].items.find(
            (item) => item.id === triggeredId,
        );

        if (task && task.frontmatter.status !== columnId) {
            task.frontmatter.status = columnId;
            try {
                await updateTask(serverUrl, task);
            } catch (err) {
                console.error("Error updating task status:", err);
            }
        }
    }

    const handleConsider = (columnId: string) => (e: CustomEvent) =>
        handleDndConsider(columnId, e);
    const handleFinalize = (columnId: string) => (e: CustomEvent) =>
        handleDndFinalize(columnId, e);

    function execCmd(command: string, value: string = "") {
        document.execCommand(command, false, value);
    }
</script>

<main class="app">
    <header class="app-header">
        <div class="title-zone">
            <h1>IronMD Board</h1>
        </div>
        <div class="sync-panel-toggle">
            <button
                class="btn-toggle"
                type="button"
                on:click={() => (localOnly = !localOnly)}
            >
                {localOnly ? "Local Only" : "Sync Mode"}
            </button>
            <input
                bind:value={serverUrl}
                placeholder="http://localhost:8080/api"
            />
            <button
                class="btn-sync"
                disabled={isSyncing}
                on:click={manuallySync}
            >
                {isSyncing ? "Syncing..." : "Sync now"}
            </button>
        </div>
    </header>

    <section class="task-creator">
        <h3>Create New Task</h3>
        <div class="form-row">
            <input
                type="text"
                class="input-title"
                bind:value={newTaskTitle}
                placeholder="Title..."
            />
            <button class="btn-create" on:click={createTaskEntry}>Add Task</button>
        </div>
    </section>

    <div class="board">
        {#each Object.keys(columns) as colKey}
            <div class="column">
                <h2>
                    {columns[colKey].name}
                    <span class="counter">{columns[colKey].items.length}</span>
                </h2>
                <div
                    class="dropzone"
                    use:dndzone={{
                        items: columns[colKey].items,
                        flipDurationMs: 200,
                        type: "tasks",
                    }}
                    on:consider={handleConsider(colKey)}
                    on:finalize={handleFinalize(colKey)}
                >
                    {#each columns[colKey].items as item (item.id)}
                        <button
                            class="card"
                            type="button"
                            on:click={() => openEditor(item)}
                        >
                            <h4>{item.frontmatter.title}</h4>

                            {#if item.frontmatter.tags && item.frontmatter.tags.length > 0}
                                <div class="card-tags">
                                    {#each item.frontmatter.tags as tag}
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
            on:keydown={(e) => {
                if (e.key == "Escape") {
                    selectedTask = null;
                }
            }}
        >
            <div class="modal-content" on:click|stopPropagation>
                <header class="modal-header">
                    <input
                        type="text"
                        class="edit-title"
                        bind:value={selectedTask.frontmatter.title}
                    />
                    <span class="task-id-badge">{selectedTask.id}</span>
                </header>

                <div class="toolbar">
                    <button on:click={() => execCmd("bold")}><b>B</b></button>
                    <button on:click={() => execCmd("italic")}><i>I</i></button>
                    <button on:click={() => execCmd("formatBlock", "<h1>")}
                        >H1</button
                    >
                    <button on:click={() => execCmd("formatBlock", "<h2>")}
                        >H2</button
                    >
                    <button on:click={() => execCmd("formatBlock", "<h3>")}
                        >H3</button
                    >
                    <button on:click={() => execCmd("insertUnorderedList")}
                        >List</button
                    >
                    <button on:click={() => execCmd("insertOrderedList")}
                        >1. List</button
                    >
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
                    <button
                        class="btn-cancel"
                        on:click={() => (selectedTask = null)}>Cancel</button
                    >
                    <button class="btn-save" on:click={saveTaskEdits}
                        >Save Changes</button
                    >
                </footer>
            </div>
        </div>
    {/if}
</main>
