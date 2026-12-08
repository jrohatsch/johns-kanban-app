<script lang="ts">
    import { getUsers, type UserAccount } from "$lib/api";
    import { onMount } from "svelte";

    export let serverUrl: string;
    export let selectedUserIds: string[] = [];
    export let availableUsers: UserAccount[] = [];

    let userSearch = "";

    $: normalizedSearch = userSearch.trim().toLocaleLowerCase();
    $: filteredUsers = availableUsers
        .filter((user) =>
            normalizedSearch
                ? user.name.toLocaleLowerCase().includes(normalizedSearch)
                : true,
        )
        .sort((left, right) => {
            const leftSelected = selectedUserIds.includes(left.id);
            const rightSelected = selectedUserIds.includes(right.id);
            if (leftSelected !== rightSelected) return leftSelected ? -1 : 1;
            return left.name.localeCompare(right.name);
        });

    async function loadAvailableUsers() {
        try {
            availableUsers = await getUsers(serverUrl);
        } catch (error) {
            console.error("Error loading users:", error);
            availableUsers = [];
        }
    }

    function toggleUser(userId: string) {
        selectedUserIds = selectedUserIds.includes(userId)
            ? selectedUserIds.filter((id) => id !== userId)
            : [...selectedUserIds, userId];
    }

    onMount(() => {
        void loadAvailableUsers();
    });
</script>

<aside class="tag-sidebar responsible-user-filter">
    <div class="tag-filter-panel">
        <div class="tag-filter-header">
            <span>Filter Responsible Users</span>
        </div>

        <div class="tag-input-row">
            <input
                type="search"
                bind:value={userSearch}
                placeholder="Search users by name"
                aria-label="Filter tasks by responsible user"
            />
        </div>

        {#if filteredUsers.length > 0}
            <div class="tag-chip-list">
                {#each filteredUsers as user}
                    <button
                        type="button"
                        class:selected={selectedUserIds.includes(user.id)}
                        class="tag-chip responsible-user-chip"
                        on:click={() => toggleUser(user.id)}
                        title={user.name}
                    >
                        {#if user.picture}
                            <img src={user.picture} alt="" class="responsible-filter-avatar" />
                        {:else}
                            <span class="responsible-filter-avatar responsible-filter-avatar-placeholder">
                                {user.name.trim().charAt(0).toUpperCase() || "?"}
                            </span>
                        {/if}
                        <span>{user.name}</span>
                    </button>
                {/each}
            </div>
        {:else}
            <div class="responsible-filter-empty">No users found</div>
        {/if}
    </div>
</aside>
