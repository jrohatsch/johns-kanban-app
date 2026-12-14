<script lang="ts">
    import { onMount } from "svelte";
    import { goto } from "$app/navigation";
    import { base } from "$lib/paths";
    import { initializeAuth, keycloak, login } from "$lib/auth";
    import "../../app.css";

    let errorMessage = "";

    onMount(async () => {
        try {
            await initializeAuth();

            if (keycloak.authenticated) {
                await goto(`${base}/`);
                return;
            }

            await login();
        } catch (error) {
            if (keycloak.authenticated) {
                await goto(`${base}/`);
                return;
            }

            errorMessage = error instanceof Error
                ? error.message
                : "Unable to start Keycloak login.";

            try {
                await login();
            } catch (loginError) {
                errorMessage = loginError instanceof Error
                    ? loginError.message
                    : "Unable to start Keycloak login.";
            }
        }
    });
</script>

<svelte:head>
    <title>Login · John's Kanban</title>
</svelte:head>

<main class="auth-page">
    <section class="auth-card">
        <h1>Login</h1>
        {#if errorMessage}
            <p class="auth-error" role="alert">{errorMessage}</p>
        {:else}
            <p>Redirecting to Keycloak...</p>
        {/if}
    </section>
</main>
