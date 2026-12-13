<script lang="ts">
    import {
        getTaskHistory,
        type TaskFieldChange,
        type TaskHistoryAction,
        type TaskHistoryEntry,
        type UserAccount,
    } from "$lib/api";
    import { diffLines, summarizeDiff, type DiffLine } from "$lib/diff";

    export let serverUrl: string;
    export let taskId: string;
    export let users: UserAccount[] = [];

    let open = false;
    let loading = false;
    let error = "";
    let history: TaskHistoryEntry[] = [];

    const ACTION_LABELS: Record<TaskHistoryAction, string> = {
        CREATED: "Created",
        UPDATED: "Updated",
        DELETED: "Deleted",
        ATTACHMENT_ADDED: "Attachment added",
        ATTACHMENT_DELETED: "Attachment removed",
    };

    const FIELD_LABELS: Record<string, string> = {
        title: "Title",
        status: "Status",
        content: "Content",
        tags: "Tags",
        responsibleUsers: "Responsible users",
        attachment: "Attachment",
    };

    type ChangeView = {
        field: string;
        label: string;
        oldText: string | null;
        newText: string | null;
        contentDiff: DiffLine[] | null;
        contentSummary: string;
    };

    type EntryView = TaskHistoryEntry & {
        actionLabel: string;
        actorLabel: string;
        dateLabel: string;
        changeViews: ChangeView[];
    };

    $: historyViews = history.map(toEntryView);

    function userNameById(id: string): string | undefined {
        return users.find((user) => user.id === id)?.name;
    }

    function formatFieldValue(field: string, value: string | null): string | null {
        if (value === null || value === "") {
            return null;
        }
        if (field === "responsibleUsers") {
            // The backend stores responsible users as comma-joined user ids.
            return value
                .split(",")
                .map((part) => part.trim())
                .filter(Boolean)
                .map((id) => userNameById(id) ?? id)
                .join(", ");
        }
        return value;
    }

    function toChangeView(change: TaskFieldChange): ChangeView {
        const isContent = change.field === "content";
        const contentDiff = isContent ? diffLines(change.oldValue ?? "", change.newValue ?? "") : null;
        const summary = contentDiff ? summarizeDiff(contentDiff) : { added: 0, removed: 0 };
        return {
            field: change.field,
            label: FIELD_LABELS[change.field] ?? change.field,
            oldText: formatFieldValue(change.field, change.oldValue),
            newText: formatFieldValue(change.field, change.newValue),
            contentDiff,
            contentSummary: `+${summary.added} / −${summary.removed} lines`,
        };
    }

    function toEntryView(entry: TaskHistoryEntry): EntryView {
        return {
            ...entry,
            actionLabel: ACTION_LABELS[entry.action] ?? entry.action,
            actorLabel: entry.actor
                ? (userNameById(entry.actor) ?? entry.actor)
                : "System",
            dateLabel: new Date(entry.createdAt).toLocaleString(undefined, {
                year: "numeric",
                month: "short",
                day: "numeric",
                hour: "2-digit",
                minute: "2-digit",
            }),
            changeViews: (entry.changes ?? []).map(toChangeView),
        };
    }

    async function loadHistory() {
        loading = true;
        error = "";
        try {
            history = await getTaskHistory(serverUrl, taskId);
        } catch (loadError) {
            console.error("Error loading task history:", loadError);
            error = "Unable to load the change history.";
        } finally {
            loading = false;
        }
    }

    function toggleHistory() {
        open = !open;
        if (open) {
            void loadHistory();
        }
    }
</script>

<div class="task-history">
    <button
        type="button"
        class="btn-cancel task-history-toggle"
        aria-expanded={open}
        on:click={toggleHistory}
    >
        {open ? "Hide history" : "Show history"}
    </button>

    {#if open}
        <section class="task-history-panel" aria-live="polite">
            <div class="task-history-panel-head">
                <h3>Change history</h3>
                {#if !loading && !error}
                    <span class="task-history-count">
                        {history.length === 1 ? "1 change" : `${history.length} changes`}
                    </span>
                {/if}
            </div>

            {#if loading}
                <p class="task-history-muted">Loading history…</p>
            {:else if error}
                <p class="auth-error">{error}</p>
                <button type="button" class="btn-cancel" on:click={loadHistory}>Retry</button>
            {:else if history.length === 0}
                <p class="task-history-muted">
                    No recorded changes yet. Changes are tracked from now on —
                    tasks created before history tracking was enabled have no entries.
                </p>
            {:else}
                <ol class="task-history-list">
                    {#each historyViews as entry (entry.id)}
                        <li class="task-history-entry">
                            <div class="task-history-entry-head">
                                <span
                                    class={`task-history-action task-history-action-${entry.action.toLowerCase()}`}
                                >
                                    {entry.actionLabel}
                                </span>
                                <span class="task-history-actor">{entry.actorLabel}</span>
                                <time datetime={entry.createdAt}>{entry.dateLabel}</time>
                            </div>

                            {#if entry.changeViews.length === 0}
                                <p class="task-history-muted">No field details recorded.</p>
                            {:else}
                                <ul class="task-history-changes">
                                    {#each entry.changeViews as change}
                                        <li>
                                            <span class="task-history-field">{change.label}</span>

                                            {#if change.field === "content" && change.contentDiff}
                                                <details
                                                    class="task-history-content-diff"
                                                    open={change.contentDiff.length <= 60}
                                                >
                                                    <summary>
                                                        View content diff ({change.contentSummary})
                                                    </summary>
                                                    <div class="task-history-diff">
                                                        {#each change.contentDiff as line}
                                                            <div
                                                                class={`task-history-diff-line task-history-diff-${line.type}`}
                                                            >
                                                                <span
                                                                    class="task-history-diff-sign"
                                                                    aria-hidden="true"
                                                                >
                                                                    {line.type === "add"
                                                                        ? "+"
                                                                        : line.type === "del"
                                                                          ? "−"
                                                                          : " "}
                                                                </span>
                                                                <span class="task-history-diff-text"
                                                                    >{line.text || " "}</span
                                                                >
                                                            </div>
                                                        {/each}
                                                    </div>
                                                </details>
                                            {:else}
                                                <span class="task-history-values">
                                                    {#if change.oldText !== null}
                                                        <span
                                                            class="task-history-value task-history-value-old"
                                                            >{change.oldText}</span
                                                        >
                                                    {/if}
                                                    {#if change.oldText !== null && change.newText !== null}
                                                        <span aria-hidden="true">→</span>
                                                    {/if}
                                                    {#if change.newText !== null}
                                                        <span
                                                            class="task-history-value task-history-value-new"
                                                            >{change.newText}</span
                                                        >
                                                    {/if}
                                                    {#if change.oldText === null && change.newText === null}
                                                        <span class="task-history-muted">—</span>
                                                    {/if}
                                                </span>
                                            {/if}
                                        </li>
                                    {/each}
                                </ul>
                            {/if}
                        </li>
                    {/each}
                </ol>
            {/if}
        </section>
    {/if}
</div>
