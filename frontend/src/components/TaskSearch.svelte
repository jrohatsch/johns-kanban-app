<script lang="ts">
    import { createEventDispatcher } from "svelte";

    export let value = "";
    export let placeholder = "Search by title or content";

    const dispatch = createEventDispatcher<{ search: string }>();

    function handleInput(event: Event) {
        const target = event.currentTarget as HTMLInputElement;
        value = target.value;
        dispatch("search", value);
    }
</script>

<div class="search-panel">
    <label class="search-label" for="task-search">Search tasks</label>
    <input
        id="task-search"
        class="search-input"
        type="search"
        {value}
        on:input={handleInput}
        {placeholder}
        aria-label="Search tasks"
    />
</div>
