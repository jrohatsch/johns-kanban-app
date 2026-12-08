<script lang="ts">
    import { onMount } from "svelte";
    import { goto } from "$app/navigation";
    import {
        BACKEND_API_URL,
        authenticateUser,
        createUser,
    } from "$lib/api";
    import "../../app.css";

    let name = "";
    let password = "";
    let picture = "";
    let isRegistering = false;
    let errorMessage = "";

    onMount(() => {
        const savedUser = localStorage.getItem("kanban-user");
        if (savedUser) {
            void goto("/");
        }
    });

    async function submit() {
        errorMessage = "";

        if (!name.trim() || !password) {
            errorMessage = "Name and password are required.";
            return;
        }

        try {
            const user = isRegistering
                ? await createUser(BACKEND_API_URL, {
                    name: name.trim(),
                    password,
                })
                : await authenticateUser(BACKEND_API_URL, {
                    name: name.trim(),
                    password,
                });

            localStorage.setItem("kanban-user", JSON.stringify(user));
            await goto("/");
        } catch {
            errorMessage = isRegistering
                ? "Account creation failed."
                : "Login failed. Please check your name and password.";
        }
    }

    function toggleMode() {
        isRegistering = !isRegistering;
        errorMessage = "";
    }
</script>

<svelte:head>
    <title>{isRegistering ? "Create account" : "Login"} · John's Kanban</title>
</svelte:head>

<main class="auth-page">
    <form class="auth-card" on:submit|preventDefault={() => void submit()}>
        <h1>{isRegistering ? "Create account" : "Login"}</h1>

        <label>
            Name
            <input bind:value={name} autocomplete="username" required />
        </label>

        <label>
            Password
            <input bind:value={password} type="password" autocomplete={isRegistering ? "new-password" : "current-password"} required />
        </label>

        {#if errorMessage}
            <p class="auth-error" role="alert">{errorMessage}</p>
        {/if}

        <button type="submit" class="auth-primary">
            {isRegistering ? "Create account" : "Login"}
        </button>

        <button type="button" class="auth-secondary" on:click={toggleMode}>
            {isRegistering ? "Already have an account? Login" : "Create an account"}
        </button>
    </form>
</main>
