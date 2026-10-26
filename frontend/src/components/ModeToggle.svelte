<script lang="ts">
    import { createEventDispatcher } from "svelte";

    export let isActive = false;
    export let activeLabel = "Edit";
    export let inactiveLabel = "Preview";

    const dispatch = createEventDispatcher<{ toggle: void }>();

    function handleClick() {
        dispatch("toggle");
    }

    $: label = isActive ? activeLabel : inactiveLabel;
</script>

<button type="button" class="preview-toggle" on:click={handleClick}>
    {label}
</button>
