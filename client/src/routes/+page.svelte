<script lang="ts">
    import { onMount } from "svelte";
    import { invoke } from "@tauri-apps/api/core";
    import { listen } from "@tauri-apps/api/event";
    import { dndzone } from "svelte-dnd-action";
    import { marked } from "marked";
    import TurndownService from "turndown";
    import "../app.css";

    let isSyncing = false;
    let newTaskTitle = "";
    let newTaskContent = "";
    let selectedTask: any = null;
    let editorHtmlContent = "";

    const turndownService = new TurndownService();

    let columns = {
        ToDo: { id: "ToDo", name: "To Do", items: [] },
        InProgress: { id: "InProgress", name: "In Progress", items: [] },
        Done: { id: "Done", name: "Done", items: [] },
    };

    let serverUrl = "localhost:8080";
    let localOnly = true;

    $: if (typeof window !== "undefined") {
        window.localStorage.setItem("ironmd-local-only", String(localOnly));
    }

    onMount(async () => {
        const savedLocalOnly = window.localStorage.getItem("ironmd-local-only");
        if (savedLocalOnly !== null) {
            localOnly = savedLocalOnly === "true";
        }

        await loadLocalTasks();
        const unlisten = await listen("git-tasks-refresh", (event) => {
            const allTasks: any = event.payload;
            distributeTasks(allTasks);

            if (selectedTask) {
                const updated = allTasks.find((t) => t.id === selectedTask.id);
                if (
                    updated &&
                    updated.markdown_content !== selectedTask.markdown_content
                ) {
                    selectedTask.markdown_content = updated.markdown_content;
                    editorHtmlContent = marked.parse(updated.markdown_content);
                }
            }
        });
        return () => {
            unlisten();
        };
    });

    async function openEditor(item: any) {
        selectedTask = { ...item };
        editorHtmlContent = await marked.parse(
            selectedTask.markdown_content || "",
        );
    }

    async function saveTaskEdits() {
        if (!selectedTask) return;
        try {
            selectedTask.markdown_content =
                turndownService.turndown(editorHtmlContent);

            await invoke("update_task_from_ui", { task: selectedTask });

            applyTaskUpdateToUI(selectedTask);
            selectedTask = null;
        } catch (e) {
            console.error("Error saving edits:", e);
        }
    }

    async function loadLocalTasks() {
        try {
            const tasks: any[] = await invoke("get_all_tasks");
            distributeTasks(tasks);
        } catch (e) {
            console.error(e);
        }
    }

    function distributeTasks(taskList: any[]) {
        columns.ToDo.items = [];
        columns.InProgress.items = [];
        columns.Done.items = [];
        taskList.forEach((t) => {
            let normalizedStatus =
                typeof t.frontmatter.status === "object"
                    ? Object.keys(t.frontmatter.status)[0]
                    : t.frontmatter.status;
            if (columns[normalizedStatus]) {
                t.frontmatter.status = normalizedStatus;
                columns[normalizedStatus].items.push(t);
            }
        });
        columns = columns;
    }

    function applyTaskUpdateToUI(task: any) {
        Object.keys(columns).forEach((key) => {
            columns[key].items = columns[key].items.filter(
                (item) => item.id !== task.id,
            );
        });
        columns[task.frontmatter.status].items.push(task);
        columns = columns;
    }

    async function createTask() {
        if (!newTaskTitle.trim()) return;
        const task = {
            id: `task-${Date.now()}`,
            frontmatter: {
                title: newTaskTitle,
                status: "ToDo",
                tags: ["New"],
            },
            markdown_content: newTaskContent,
        };
        try {
            applyTaskUpdateToUI(task);
            await invoke("update_task_from_ui", { task });
            newTaskTitle = "";
            newTaskContent = "";
        } catch (e) {
            console.error(e);
        }
    }

    async function manuallySync() {
        isSyncing = true;
        try {
            await invoke("update_server_url", { serverUrl: serverUrl });
            const freshTasks: any[] = await invoke("trigger_manual_sync");
            distributeTasks(freshTasks);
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
        columns = columns;

        const triggeredId = e.detail.info.id;
        const task = columns[columnId].items.find(
            (item) => item.id === triggeredId,
        );

        if (task && task.frontmatter.status !== columnId) {
            task.frontmatter.status = columnId;
            try {
                await invoke("update_task_from_ui", { task });
            } catch (err) {
                console.error(
                    "Error updating task status via invocation:",
                    err,
                );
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
            {#if !localOnly}
                <input
                    bind:value={serverUrl}
                    placeholder="192.168.178.139:8080"
                />
                <button
                    class="btn-sync"
                    disabled={isSyncing}
                    on:click={manuallySync}
                >
                    {isSyncing ? "Syncing..." : "Sync now"}
                </button>
            {/if}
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
            <button class="btn-create" on:click={createTask}>Add Task</button>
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
