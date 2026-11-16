<script lang="ts">
    import { createTag, getAvailableTags } from "$lib/api";
    import { onMount } from "svelte";

    export let serverUrl: string;
    export let selectedTags: string[] = [];
    export let mode: "filter" | "task" = "filter";

    let tagInput = "";
    let availableTags: string[] = [];

    $: normalizedTagInput = tagInput.trim();
    $: filteredTags = normalizedTagInput
        ? availableTags.filter((tag) =>
              tag.toLowerCase().includes(normalizedTagInput.toLowerCase()),
          )
        : availableTags;
    $: canCreateTag =
        normalizedTagInput.length > 0 &&
        !availableTags.some(
            (tag) => tag.toLowerCase() === normalizedTagInput.toLowerCase(),
        );

    async function loadAvailableTags() {
        try {
            const tags = await getAvailableTags(serverUrl, 0, 100);
            availableTags = tags
                .map((tag) => tag.trim())
                .filter(Boolean)
                .sort((left, right) => left.localeCompare(right));
        } catch (error) {
            console.error("Error loading tags:", error);
            availableTags = [];
        }
    }

    async function handleTagAction() {
        const newTag = normalizedTagInput;
        if (!newTag) {
            return;
        }

        const existingTag = availableTags.find(
            (tag) => tag.toLowerCase() === newTag.toLowerCase(),
        );

        if (existingTag) {
            toggleTag(existingTag);
            tagInput = "";
            return;
        }

        try {
            const createdTag = await createTag(serverUrl, newTag);
            if (!createdTag) {
                return;
            }

            availableTags = [...new Set([...availableTags, createdTag])].sort((left, right) =>
                left.localeCompare(right),
            );
            selectedTags = [...new Set([...selectedTags, createdTag])];
            tagInput = "";
        } catch (error) {
            console.error("Error creating tag:", error);
        }
    }

    function toggleTag(tag: string) {
        selectedTags = selectedTags.includes(tag)
            ? selectedTags.filter((item) => item !== tag)
            : [...selectedTags, tag];
    }

    onMount(() => {
        void loadAvailableTags();
    });
</script>

<aside class="tag-sidebar">
    <div class="tag-filter-panel">
        <div class="tag-filter-header">
            <span>{mode === "task" ? "Task Tags" : "Filter Tags"}</span>
        </div>

        <div class="tag-input-row">
            <input
                type="text"
                bind:value={tagInput}
                placeholder={mode === "task" ? "Search or assign tag" : "Search or create tag"}
                aria-label={mode === "task" ? "Search or assign tag" : "Search or create tag"}
                on:keydown={(event) => {
                    if (event.key === "Enter") {
                        event.preventDefault();
                        void handleTagAction();
                    }
                }}
            />
            <button
                type="button"
                class="btn-small"
                on:click={() => void handleTagAction()}
                disabled={!normalizedTagInput}
            >
                {canCreateTag ? "Create" : "Select"}
            </button>
        </div>

        {#if normalizedTagInput && canCreateTag}
            <div class="tag-create-hint-wrap">
                <div class="tag-create-hint">
                    Tag not found. Create "{normalizedTagInput}".
                </div>
                <button
                    type="button"
                    class="btn-small tag-create-inline-button"
                    on:click={() => void handleTagAction()}
                >
                    Create tag
                </button>
            </div>
        {/if}

        {#if filteredTags.length > 0}
            <div class="tag-chip-list">
                {#each filteredTags as tag}
                    <button
                        type="button"
                        class:selected={selectedTags.includes(tag)}
                        class="tag-chip"
                        on:click={() => toggleTag(tag)}
                    >
                        {tag}
                    </button>
                {/each}
            </div>
        {/if}
    </div>
</aside>
