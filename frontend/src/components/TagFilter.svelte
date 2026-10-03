<script lang="ts">
    import { getAvailableTags } from "$lib/api";

    export let serverUrl: string;
    export let selectedTags: string[] = [];

    let tagInput = "";
    let availableTags: string[] = [];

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

    function searchTagInput() {
        const normalized = tagInput.trim();
        if (!normalized) {
            selectedTags = [];
            loadAvailableTags();
            return;
        }

        const matches = availableTags.filter((tag) =>
            tag.toLowerCase().includes(normalized.toLowerCase()),
        );
        selectedTags = matches;
        void loadAvailableTags();
    }

    function toggleTag(tag: string) {
        selectedTags = selectedTags.includes(tag)
            ? selectedTags.filter((item) => item !== tag)
            : [...selectedTags, tag];
    }

    $: if (serverUrl) {
        void loadAvailableTags();
    }
</script>

<aside class="tag-sidebar">
    <div class="tag-filter-panel">
        <div class="tag-filter-header">
            <span>Tags</span>
        </div>

        <div class="tag-input-row">
            <input
                type="text"
                bind:value={tagInput}
                placeholder="Search tags"
                aria-label="Search tags"
                on:input={() => searchTagInput()}
                on:keydown={(event) => {
                    if (event.key === "Enter") {
                        event.preventDefault();
                        searchTagInput();
                    }
                }}
            />
            <button type="button" class="btn-small" on:click={searchTagInput}>
                Search
            </button>
        </div>

        {#if availableTags.length > 0}
            <div class="tag-chip-list">
                {#each availableTags as tag}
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

        {#if selectedTags.length > 0}
            <div class="selected-tag-list">
                {#each selectedTags as tag}
                    <button
                        type="button"
                        class="selected-tag"
                        on:click={() => toggleTag(tag)}
                    >
                        {tag} ×
                    </button>
                {/each}
            </div>
        {/if}
    </div>
</aside>
