<script lang="ts">
    import { onMount } from "svelte";
    import { page } from "$app/state";
    import { marked } from "marked";
    import {
        BACKEND_API_URL,
        copyTask,
        deleteTask,
        getCurrentUser,
        getStatuses,
        getTasks,
        getUsers,
        normalizeStatus,
        updateTask,
        uploadTaskAttachment,
        type Task,
        type TaskAttachment,
        type UserAccount,
    } from "$lib/api";
    import "../../../app.css";
    import { goto } from "$app/navigation";
    import { base } from "$lib/paths";
    import ModeToggle from "../../../components/ModeToggle.svelte";
    import TaskHistory from "../../../components/TaskHistory.svelte";
    import TagFilter from "../../../components/TagFilter.svelte";

    let task: Task | null = null;
    let editorMarkdownContent = "";
    let showPreview = true;
    let availableStatuses: string[] = [];
    let availableUsers: UserAccount[] = [];
    let responsibleUserSearch = "";
    let isLoading = true;
    let serverUrl = BACKEND_API_URL;
    let attachmentInput: HTMLInputElement | null = null;
    let uploadingAttachment = false;
    let attachmentError = "";
    let attachmentSuccess = "";
    let copyingTask = false;
    let deletingTask = false;
    let copyDeleteError = "";

    // Task lists (`- [ ] item`) render as disabled checkboxes; enable and
    // tag them so they can be ticked in the preview (see
    // handlePreviewCheckboxChange, which writes the state back to the
    // markdown source).
    $: previewHtml = (marked.parse(editorMarkdownContent || "") as string).replace(
        /<input((?: checked="")?) disabled="" type="checkbox">/g,
        '<input$1 type="checkbox" data-task-checkbox>',
    );
    $: filteredResponsibleUsers = availableUsers
        .filter((user) => user.name.toLocaleLowerCase().includes(responsibleUserSearch.trim().toLocaleLowerCase()))
        .sort((left, right) => {
            const leftSelected = task?.responsibleUsers?.includes(left.id) ? 1 : 0;
            const rightSelected = task?.responsibleUsers?.includes(right.id) ? 1 : 0;
            if (leftSelected !== rightSelected) return rightSelected - leftSelected;
            return left.name.localeCompare(right.name);
        });

    onMount(async () => {
        await Promise.all([loadAvailableStatuses(), loadAvailableUsers()]);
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

    async function loadAvailableUsers() {
        // Provision newly registered Keycloak users first (GET /users/me
        // creates the backend row on first call), otherwise they are
        // missing from the responsible-user list until visiting /user.
        try {
            await getCurrentUser(serverUrl);
        } catch (error) {
            console.error("Error provisioning current user:", error);
        }
        try {
            availableUsers = await getUsers(serverUrl);
        } catch (error) {
            console.error("Error loading users:", error);
            availableUsers = [];
        }
    }

    async function loadTask() {
        const taskId = page.params.id;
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

            task = {
                ...found,
                status: normalizeStatus(found.status),
                responsibleUsers: [...new Set(found.responsibleUsers ?? [])],
            };
            editorMarkdownContent = task.content ?? "";
            showPreview = true;
        } catch (error) {
            console.error("Error loading task:", error);
            task = null;
        } finally {
            isLoading = false;
        }
    }

    async function saveTaskEdits() {
        if (!task) return;

        try {
            await updateTask(serverUrl, task.id, {
                title: task.title ?? "",
                tags: task.tags ?? [],
                status: normalizeStatus(task.status),
                content: editorMarkdownContent,
                responsibleUsers: task.responsibleUsers ?? [],
            });

            goto(`${base}/`);

        } catch (error) {
            console.error("Error saving task:", error);
        }
    }

    async function copyCurrentTask() {
        if (!task || copyingTask) return;
        copyingTask = true;
        copyDeleteError = "";
        try {
            // Copies the last saved version of the task (including attachments).
            const copied = await copyTask(serverUrl, task.id);
            await goto(`${base}/task/${encodeURIComponent(copied.id)}`);
        } catch (error) {
            console.error("Error copying task:", error);
            copyDeleteError = "Unable to copy the task.";
            copyingTask = false;
        }
    }

    async function deleteCurrentTask() {
        if (!task || deletingTask) return;
        if (!window.confirm(`Delete "${task.title?.trim() || "this task"}"? This cannot be undone.`)) return;
        deletingTask = true;
        copyDeleteError = "";
        try {
            await deleteTask(serverUrl, task.id);
            await goto(`${base}/`);
        } catch (error) {
            console.error("Error deleting task:", error);
            copyDeleteError = "Unable to delete the task.";
            deletingTask = false;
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

    function attachmentMarkdownLink(attachment: TaskAttachment): string {
        // Escape characters that would break markdown link syntax.
        const label = attachment.originalFilename
            .replace(/\\/g, "\\\\")
            .replace(/\[/g, "\\[")
            .replace(/]/g, "\\]");
        // downloadUrl is app-relative ("/api/tasks/..."); resolve it against
        // the configured API base so the link also works when the frontend
        // talks to the backend directly (dev setup without the nginx proxy).
        const path = attachment.downloadUrl.startsWith("/api/")
            ? attachment.downloadUrl.slice("/api".length)
            : attachment.downloadUrl;
        // Demo mode returns data: URLs directly (no server to fetch from).
        if (attachment.downloadUrl.startsWith("data:")) {
            return `[${label}](${attachment.downloadUrl})`;
        }
        const url = `${serverUrl.replace(/\/$/, "")}${path}`;
        return `[${label}](${url})`;
    }

    function insertTextAtCursor(text: string) {
        const textarea = document.getElementById(
            "markdown-editor",
        ) as HTMLTextAreaElement | null;

        if (!textarea) {
            const separator =
                editorMarkdownContent && !/\s$/.test(editorMarkdownContent) ? " " : "";
            editorMarkdownContent = `${editorMarkdownContent}${separator}${text}`;
            return;
        }

        const start = textarea.selectionStart ?? editorMarkdownContent.length;
        const end = textarea.selectionEnd ?? start;
        editorMarkdownContent =
            editorMarkdownContent.slice(0, start) +
            text +
            editorMarkdownContent.slice(end);

        requestAnimationFrame(() => {
            textarea.focus();
            const cursor = start + text.length;
            textarea.selectionStart = cursor;
            textarea.selectionEnd = cursor;
        });
    }

    function insertLink() {
        const textarea = document.getElementById(
            "markdown-editor",
        ) as HTMLTextAreaElement | null;
        const start = textarea?.selectionStart ?? editorMarkdownContent.length;
        const end = textarea?.selectionEnd ?? start;
        const selectedText = editorMarkdownContent.slice(start, end);

        const enteredUrl = window.prompt("Enter the URL to link to:", "https://")?.trim();
        if (!enteredUrl) return;

        let url = enteredUrl.replace(/\s+/g, "%20");
        if (
            !/^[a-z][a-z0-9+.-]*:/i.test(url) &&
            !url.startsWith("/") &&
            !url.startsWith("#")
        ) {
            url = `https://${url}`;
        }
        // Parentheses/spaces in the destination need the <...> form.
        const destination = /[()<>]/.test(url)
            ? `<${url.replace(/>/g, "%3E")}>`
            : url;

        let label = selectedText;
        if (!label) {
            const enteredLabel = window.prompt("Text for the link:", url);
            if (enteredLabel === null) return;
            label = enteredLabel.trim() || url;
        }
        const safeLabel = label
            .replace(/\\/g, "\\\\")
            .replace(/\[/g, "\\[")
            .replace(/]/g, "\\]");
        const markdownLink = `[${safeLabel}](${destination})`;

        editorMarkdownContent =
            editorMarkdownContent.slice(0, start) +
            markdownLink +
            editorMarkdownContent.slice(end);

        requestAnimationFrame(() => {
            textarea?.focus();
            if (textarea) {
                textarea.selectionStart = start + 1;
                textarea.selectionEnd = start + 1 + safeLabel.length;
            }
        });
    }

    function insertCheckbox() {
        const textarea = document.getElementById(
            "markdown-editor",
        ) as HTMLTextAreaElement | null;
        const start = textarea?.selectionStart ?? editorMarkdownContent.length;
        const end = textarea?.selectionEnd ?? start;
        const lineStart = editorMarkdownContent.lastIndexOf("\n", start - 1) + 1;
        const beforeOnLine = editorMarkdownContent.slice(lineStart, start);
        // At the start of a line just add the checkbox; mid-line, first
        // break onto a new line so the list item stays well-formed.
        const inserted = beforeOnLine === "" ? "- [ ] " : "\n- [ ] ";
        editorMarkdownContent =
            editorMarkdownContent.slice(0, start) +
            inserted +
            editorMarkdownContent.slice(end);

        requestAnimationFrame(() => {
            textarea?.focus();
            if (textarea) {
                const cursor = start + inserted.length;
                textarea.selectionStart = cursor;
                textarea.selectionEnd = cursor;
            }
        });
    }

    // Enter continues lists: `- item` -> `- `, `- [ ] item` -> `- [ ] `,
    // `1. item` -> `2. …`; Enter on an empty item exits the list.
    function handleEditorKeydown(event: KeyboardEvent) {
        if (
            event.key !== "Enter" ||
            event.shiftKey ||
            event.altKey ||
            event.ctrlKey ||
            event.metaKey ||
            event.isComposing
        ) {
            return;
        }
        const textarea = event.currentTarget as HTMLTextAreaElement;
        const start = textarea.selectionStart;
        const end = textarea.selectionEnd;
        if (start === null || end === null) return;

        const before = editorMarkdownContent.slice(0, start);
        const after = editorMarkdownContent.slice(end);
        const lineStart = before.lastIndexOf("\n") + 1;
        const currentLine = before.slice(lineStart);

        const checkbox = currentLine.match(/^(\s*(?:>\s*)*)([-*+]) \[[ xX]\](.*)$/);
        const bullet = currentLine.match(/^(\s*(?:>\s*)*)([-*+])(.*)$/);
        const ordered = currentLine.match(/^(\s*)(\d+)([.)])(.*)$/);
        const match = checkbox ?? bullet ?? ordered;
        if (!match) return;

        const itemText =
            ordered && !checkbox && !bullet ? ordered[4] : match[match.length - 1];
        const afterOnLine = after.split("\n")[0];
        event.preventDefault();

        if (itemText.trim() === "" && afterOnLine.trim() === "") {
            // Empty item: drop the list marker instead of continuing.
            editorMarkdownContent = before.slice(0, lineStart) + after;
            requestAnimationFrame(() => {
                textarea.focus();
                textarea.selectionStart = lineStart;
                textarea.selectionEnd = lineStart;
            });
            return;
        }

        let continuation: string;
        if (checkbox) {
            continuation = `\n${checkbox[1]}${checkbox[2]} [ ] `;
        } else if (bullet) {
            continuation = `\n${bullet[1]}${bullet[2]} `;
        } else {
            continuation = `\n${ordered![1]}${Number(ordered![2]) + 1}${ordered![3]} `;
        }
        editorMarkdownContent = before + continuation + after;
        requestAnimationFrame(() => {
            textarea.focus();
            const cursor = start + continuation.length;
            textarea.selectionStart = cursor;
            textarea.selectionEnd = cursor;
        });
    }

    // Ticking a checkbox in the preview flips the matching `- [ ]` /
    // `- [x]` marker in the markdown source (same order as rendered).
    function handlePreviewCheckboxChange(event: Event) {
        const input = event.target as HTMLInputElement;
        if (!input.matches?.("input[data-task-checkbox]")) return;
        const preview = input.closest(".markdown-preview");
        if (!preview) return;
        const checkboxes = Array.from(
            preview.querySelectorAll<HTMLInputElement>("input[data-task-checkbox]"),
        );
        toggleTaskCheckbox(checkboxes.indexOf(input), input.checked);
    }

    function toggleTaskCheckbox(index: number, checked: boolean) {
        if (index < 0) return;
        const lines = editorMarkdownContent.split("\n");
        let seen = -1;
        let fence: string | null = null;
        for (let i = 0; i < lines.length; i++) {
            const trimmed = lines[i].trimStart();
            const fenceMatch = trimmed.match(/^(```+|~~~+)/);
            if (fenceMatch) {
                if (fence === null) fence = fenceMatch[1].slice(0, 3);
                else if (trimmed.startsWith(fence)) fence = null;
                continue;
            }
            if (fence !== null) continue;
            const match = lines[i].match(/^(\s*(?:>\s*)*[-*+] \[)([ xX])(\].*)$/);
            if (!match) continue;
            seen++;
            if (seen === index) {
                lines[i] = `${match[1]}${checked ? "x" : " "}${match[3]}`;
                editorMarkdownContent = lines.join("\n");
                return;
            }
        }
    }

    async function handleAttachmentFile(event: Event) {
        const input = event.target as HTMLInputElement;
        const file = input.files?.[0];
        // Reset so selecting the same file again fires a new change event.
        input.value = "";
        if (!file || !task) return;

        uploadingAttachment = true;
        attachmentError = "";
        attachmentSuccess = "";
        try {
            const attachment = await uploadTaskAttachment(serverUrl, task.id, file);
            insertTextAtCursor(attachmentMarkdownLink(attachment));
            attachmentSuccess = `Uploaded ${attachment.originalFilename} — link inserted into the document. Remember to save your changes.`;
        } catch (error) {
            console.error("Error uploading attachment:", error);
            attachmentError = "Unable to upload attachment.";
        } finally {
            uploadingAttachment = false;
        }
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
        if (command === "checkbox") {
            insertCheckbox();
            return;
        }
        if (command === "toggle-preview") {
            showPreview = !showPreview;
        }
    }

    $: filteredUsers = availableUsers
        .filter((user) =>
            user.name.toLowerCase().includes(responsibleUserSearch.toLowerCase()),
        )
        .sort((a, b) => a.name.localeCompare(b.name));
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
                <a class="back-link" href="{base}/">← Back to board</a>
                <span class="task-id-badge">{task.id}</span>
            </header>

            <TaskHistory {serverUrl} taskId={task.id} users={availableUsers} />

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

                    <div class="responsible-users-panel">
                        <span class="status-label">Responsible users</span>
                        {#if availableUsers.length === 0}
                            <span class="responsible-users-empty">No users available</span>
                        {:else}
                            <input
                                type="search"
                                class="responsible-user-search"
                                bind:value={responsibleUserSearch}
                                placeholder="Search users by name"
                                aria-label="Search responsible users by name"
                            />
                            {#if filteredResponsibleUsers.length === 0}
                                <span class="responsible-users-empty">No matching users</span>
                            {:else}
                                <div class="responsible-users-list">
                                    {#each filteredResponsibleUsers as user}
                                        <label class="responsible-user-option">
                                            <input
                                                type="checkbox"
                                                bind:group={task.responsibleUsers}
                                                value={user.id}
                                            />
                                            {#if user.picture}
                                                <img src={user.picture} alt="" class="responsible-user-avatar" />
                                            {:else}
                                                <span class="responsible-user-avatar responsible-user-placeholder">
                                                    {user.name.trim().charAt(0).toUpperCase() || "?"}
                                                </span>
                                            {/if}
                                            <span>{user.name}</span>
                                        </label>
                                    {/each}
                                </div>
                            {/if}
                        {/if}
                    </div>

                    <TagFilter
                        bind:serverUrl
                        bind:selectedTags={task.tags}
                        mode="task"
                    />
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
                                    on:click={() => execCmd("ordered-list")}>1. List</button>
                                <button
                                    type="button"
                                    on:click={() => execCmd("checkbox")}>Checkbox</button
                                >
                                <button type="button" on:click={insertLink}>Add link</button>
                                <button
                                    type="button"
                                    disabled={uploadingAttachment}
                                    on:click={() => attachmentInput?.click()}
                                    >{uploadingAttachment
                                        ? "Uploading…"
                                        : "Upload attachment"}</button
                                >
                                <input
                                    type="file"
                                    bind:this={attachmentInput}
                                    class="attachment-input"
                                    hidden
                                    on:change={handleAttachmentFile}
                                />
                            </div>
                        {/if}
                    </div>

                    {#if attachmentError}
                        <p class="auth-error">{attachmentError}</p>
                    {/if}
                    {#if attachmentSuccess}
                        <p class="auth-success">{attachmentSuccess}</p>
                    {/if}

                    <div class="editor-workspace">
                        <div class="editor-pane">
                            <label for="markdown-editor">Document Content</label>
                            {#if showPreview}
                                <div
                                    class="markdown-preview"
                                    aria-live="polite"
                                    on:change={handlePreviewCheckboxChange}
                                >
                                    {@html previewHtml}
                                </div>
                            {:else}
                                <textarea
                                    id="markdown-editor"
                                    class="markdown-editor"
                                    bind:value={editorMarkdownContent}
                                    on:keydown={handleEditorKeydown}
                                ></textarea>
                            {/if}
                        </div>
                    </div>

                    {#if copyDeleteError}
                        <p class="auth-error">{copyDeleteError}</p>
                    {/if}

                    <div class="task-page-actions">
                        <button
                            type="button"
                            class="btn-delete"
                            disabled={deletingTask || copyingTask}
                            on:click={deleteCurrentTask}
                        >
                            {deletingTask ? "Deleting…" : "Delete task"}
                        </button>
                        <button
                            type="button"
                            class="btn-cancel"
                            disabled={copyingTask || deletingTask}
                            title="Duplicates the last saved version, including attachments"
                            on:click={copyCurrentTask}
                        >
                            {copyingTask ? "Copying…" : "Copy task"}
                        </button>
                        <a class="btn-cancel" href="{base}/">Cancel</a>
                        <button class="btn-save" on:click={saveTaskEdits}>Save Changes</button>
                    </div>
                </section>
            </div>
        </div>
    {:else}
        <div class="task-empty-state">
            <p>Task not found.</p>
            <a class="btn-save" href="{base}/">Back to board</a>
        </div>
    {/if}
</main>
