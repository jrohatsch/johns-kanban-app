<script lang="ts">
    import { onMount } from "svelte";
    import { page } from "$app/stores";
    import { marked } from "marked";
    import {
        DEFAULT_API_BASE_URL,
        getAvailableTags,
        getStatuses,
        getTasks,
        normalizeStatus,
        updateTask,
        type Task,
    } from "$lib/api";
    import "../../../app.css";
    import { goto } from "$app/navigation";
    import ModeToggle from "../../../components/ModeToggle.svelte";

    let task: Task | null = null;
    let editorMarkdownContent = "";
    let showPreview = true;
    let tagDraft = "";
    let tagSearch = "";
    let availableTags: string[] = [];
    let availableStatuses: string[] = [];
    let isLoading = true;
    let serverUrl = DEFAULT_API_BASE_URL;

    $: previewHtml = marked.parse(editorMarkdownContent || "") as string;
    $: filteredAvailableTags = availableTags.filter((tag) =>
        tag.toLowerCase().includes(tagSearch.toLowerCase()),
    );

    onMount(async () => {
        await loadAvailableStatuses();
        await loadAvailableTags();
        await loadTask();
    });

    async function loadAvailableStatuses() {
        try {
            const statuses = await getStatuses(serverUrl, 0, 1000);
            availableStatuses = statuses
                .map((status) => normalizeStatus(status).trim())
                .filter(Boolean)
                .filter((status, index, all) => all.indexOf(status) === index)
                .sort((left, right) => left.localeCompare(right));

            if (task && task.status && !availableStatuses.includes(task.status)) {
                availableStatuses = [...availableStatuses, normalizeStatus(task.status)]
                    .filter((status, index, all) => all.indexOf(status) === index)
                    .sort((left, right) => left.localeCompare(right));
            }
        } catch (error) {
            console.error("Error loading statuses:", error);
            availableStatuses = [];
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

    async function loadTask() {
        const taskId = $page.params.id;
        if (!taskId) {
            task = null;
            isLoading = false;
            return;
        }

        try {
            const tasks = await getTasks(serverUrl, { size: 1000 });
            const found = tasks.find((item) => item.id === taskId);
            if (!found) {
                task = null;
                return;
            }

            task = { ...found, status: normalizeStatus(found.status) };
            editorMarkdownContent = task.content ?? "";
            showPreview = true;
        } catch (error) {
            console.error("Error loading task:", error);
            task = null;
        } finally {
            isLoading = false;
        }
    }

    function updateTaskState(nextTags: string[]) {
        if (!task) return;
        task = { ...task, tags: nextTags };
    }

    function toggleTaskTag(tag: string) {
        if (!task) return;

        const currentTags = task.tags ?? [];
        const nextTags = currentTags.includes(tag)
            ? currentTags.filter((item) => item !== tag)
            : [...currentTags, tag];

        updateTaskState(nextTags);
    }

    function addSelectedTaskTag() {
        if (!task) return;

        const parsedTags = tagDraft
            .split(/[\s,]+/)
            .map((tag) => tag.trim())
            .filter(Boolean);

        if (parsedTags.length === 0) {
            return;
        }

        const nextTags = [...new Set([...(task.tags ?? []), ...parsedTags])];
        updateTaskState(nextTags);
        tagDraft = "";

        for (const tag of parsedTags) {
            if (!availableTags.includes(tag)) {
                availableTags = [...availableTags, tag].sort((left, right) =>
                    left.localeCompare(right),
                );
            }
        }
    }

    function removeSelectedTaskTag(tagToRemove: string) {
        if (!task) return;
        updateTaskState((task.tags ?? []).filter((tag) => tag !== tagToRemove));
    }

    async function saveTaskEdits() {
        if (!task) return;

        try {
            await updateTask(serverUrl, task.id, {
                title: task.title ?? "",
                tags: task.tags ?? [],
                status: normalizeStatus(task.status),
                content: editorMarkdownContent,
            });

            goto("/");

        } catch (error) {
            console.error("Error saving task:", error);
        }
    }

    function insertMarkdownText(
        prefix: string,
        suffix = "",
        placeholder = "text",
    ) {
        const textarea = document.getElementById(
            "markdown-editor",
        ) as HTMLTextAreaElement | null;

        if (!textarea) return;

        const start = textarea.selectionStart;
        const end = textarea.selectionEnd;
        const selectedText =
            editorMarkdownContent.slice(start, end) || placeholder;
        const updatedValue =
            editorMarkdownContent.slice(0, start) +
            prefix +
            selectedText +
            suffix +
            editorMarkdownContent.slice(end);

        editorMarkdownContent = updatedValue;

        requestAnimationFrame(() => {
            textarea.focus();
            const cursorStart = start + prefix.length;
            const cursorEnd = cursorStart + selectedText.length;
            textarea.selectionStart = cursorStart;
            textarea.selectionEnd = cursorEnd;
        });
    }

    function execCmd(command: string) {
        if (command === "bold") {
            insertMarkdownText("**", "**", "bold text");
            return;
        }
        if (command === "italic") {
            insertMarkdownText("*", "*", "italic text");
            return;
        }
        if (command === "h1") {
            insertMarkdownText("# ", "", "Heading");
            return;
        }
        if (command === "h2") {
            insertMarkdownText("## ", "", "Heading");
            return;
        }
        if (command === "h3") {
            insertMarkdownText("### ", "", "Heading");
            return;
        }
        if (command === "unordered-list") {
            insertMarkdownText("- ", "", "list item");
            return;
        }
        if (command === "ordered-list") {
            insertMarkdownText("1. ", "", "list item");
            return;
        }
        if (command === "toggle-preview") {
            showPreview = !showPreview;
        }
    }
</script>

<svelte:head>
    <title>John's Kanban Board</title>
</svelte:head>

<main class="task-page">
    {#if isLoading}
        <div class="task-detail-card">
            <div class="task-empty-state">
                <p>Loading task…</p>
            </div>
        </div>
    {:else if task}
        <div class="task-detail-card">
            <header class="task-detail-header">
                <a class="back-link" href="/">← Back to board</a>
                <span class="task-id-badge">{task.id}</span>
            </header>

            <div class="task-detail-grid">
                <aside class="task-tag-panel">
                    <div class="status-panel">
                        <label class="status-label" for="task-status">Status</label>
                        <select id="task-status" class="status-select" bind:value={task.status}>
                            {#if availableStatuses.length === 0}
                                <option value={normalizeStatus(task.status)} selected>
                                    {normalizeStatus(task.status)}
                                </option>
                            {:else}
                                {#each availableStatuses as status}
                                    <option value={status}>{status}</option>
                                {/each}
                            {/if}
                        </select>
                    </div>

                    <div class="task-tag-panel-header">
                        <span class="tags-label">Tags</span>
                    </div>

                    <input
                        type="text"
                        class="tag-search-input"
                        bind:value={tagSearch}
                        placeholder="Search tags"
                        aria-label="Search tags"
                    />

                    {#if filteredAvailableTags.length > 0}
                        <div class="tag-dropdown-list">
                            {#each filteredAvailableTags as tag}
                                <button
                                    type="button"
                                    class:selected={(task.tags ?? []).includes(tag)}
                                    class="tag-dropdown-item"
                                    on:click={() => toggleTaskTag(tag)}
                                >
                                    <span>{tag}</span>
                                    {#if (task.tags ?? []).includes(tag)}
                                        <span class="tag-check">✓</span>
                                    {/if}
                                </button>
                            {/each}
                        </div>
                    {:else}
                        <div class="empty-tag-state">No matching tags</div>
                    {/if}

                    <div class="task-tag-create-row">
                        <input
                            type="text"
                            bind:value={tagDraft}
                            placeholder="Create tag"
                            aria-label="Create task tag"
                            on:keydown={(event) => {
                                if (event.key === "Enter") {
                                    event.preventDefault();
                                    addSelectedTaskTag();
                                }
                            }}
                        />
                        <button
                            type="button"
                            class="btn-small"
                            on:click={addSelectedTaskTag}
                        >
                            Add
                        </button>
                    </div>

                    <div class="selected-task-tags">
                        {#if task.tags && task.tags.length > 0}
                            {#each task.tags as tag}
                                <span class="editor-tag">
                                    {tag}
                                    <button
                                        type="button"
                                        class="tag-remove-btn"
                                        aria-label={`Remove tag ${tag}`}
                                        on:click={() =>
                                            removeSelectedTaskTag(tag)}
                                    >
                                        ×
                                    </button>
                                </span>
                            {/each}
                        {:else}
                            <span class="empty-tag-state">No tags assigned</span>
                        {/if}
                    </div>
                </aside>

                <section class="task-detail-main">
                    <div class="task-top-row">
                        <input
                            type="text"
                            class="edit-title"
                            bind:value={task.title}
                            placeholder="Task title"
                        />
                    </div>

                    <div class="editor-toolbar-row">
                        <div class="mode-toggle-group">
                            <ModeToggle
                                isActive={showPreview}
                                activeLabel="Edit"
                                inactiveLabel="Preview"
                                on:toggle={() => execCmd("toggle-preview")}
                            />
                        </div>

                        {#if !showPreview}
                            <div class="toolbar">
                                <button type="button" on:click={() => execCmd("bold")}
                                    ><b>B</b></button
                                >
                                <button type="button" on:click={() => execCmd("italic")}
                                    ><i>I</i></button
                                >
                                <button type="button" on:click={() => execCmd("h1")}
                                    >H1</button
                                >
                                <button type="button" on:click={() => execCmd("h2")}
                                    >H2</button
                                >
                                <button type="button" on:click={() => execCmd("h3")}
                                    >H3</button
                                >
                                <button
                                    type="button"
                                    on:click={() => execCmd("unordered-list")}>List</button
                                >
                                <button
                                    type="button"
                                    on:click={() => execCmd("ordered-list")}>1. List</button
                                >
                            </div>
                        {/if}
                    </div>

                    <div class="editor-workspace">
                        <div class="editor-pane">
                            <label for="markdown-editor">Document Content</label>
                            {#if showPreview}
                                <div class="markdown-preview" aria-live="polite">
                                    {@html previewHtml}
                                </div>
                            {:else}
                                <textarea
                                    id="markdown-editor"
                                    class="markdown-editor"
                                    bind:value={editorMarkdownContent}
                                ></textarea>
                            {/if}
                        </div>
                    </div>

                    <div class="task-page-actions">
                        <a class="btn-cancel" href="/">Cancel</a>
                        <button class="btn-save" on:click={saveTaskEdits}>Save Changes</button>
                    </div>
                </section>
            </div>
        </div>
    {:else}
        <div class="task-empty-state">
            <p>Task not found.</p>
            <a class="btn-save" href="/">Back to board</a>
        </div>
    {/if}
</main>
