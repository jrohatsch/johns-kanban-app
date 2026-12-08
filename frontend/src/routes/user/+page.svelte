<script lang="ts">
    import { onMount } from "svelte";
    import { goto } from "$app/navigation";
    import {
        BACKEND_API_URL,
        deleteUser,
        updateUser,
        uploadUserPicture,
        deleteUserPicture,
        type UserAccount,
    } from "$lib/api";
    import "../../app.css";

    let user: UserAccount | null = null;
    let name = "";
    let picture = "";
    let password = "";
    let confirmPassword = "";
    let errorMessage = "";
    let successMessage = "";
    let uploading = false;
    let previewUrl = "";
    let pictureInput: HTMLInputElement;

    onMount(() => {
        const savedUser = localStorage.getItem("kanban-user");
        if (!savedUser) {
            void goto("/login");
            return;
        }

        try {
            user = JSON.parse(savedUser) as UserAccount;
            name = user.name;
            picture = user.picture ?? "";
        } catch {
            localStorage.removeItem("kanban-user");
            void goto("/login");
        }
    });

    async function saveProfile() {
        if (!user) return;

        errorMessage = "";
        successMessage = "";

        if (password && password !== confirmPassword) {
            errorMessage = "Passwords do not match.";
            return;
        }

        try {
            const updated = await updateUser(BACKEND_API_URL, user.id, {
                name: name.trim(),
                picture: picture.trim(),
                ...(password ? { password } : {}),
            });

            user = updated;
            localStorage.setItem("kanban-user", JSON.stringify(updated));
            password = "";
            confirmPassword = "";
            successMessage = "Profile updated.";
        } catch (error) {
            errorMessage = error instanceof Error
                ? error.message
                : "Unable to update profile.";
        }
    }

    async function logout() {
        localStorage.removeItem("kanban-user");
        await goto("/login");
    }

    async function removeAccount() {
        if (!user) return;
        if (!window.confirm("Delete this user account?")) return;

        try {
            await deleteUser(BACKEND_API_URL, user.id);
            await logout();
        } catch (error) {
            errorMessage = error instanceof Error
                ? error.message
                : "Unable to delete account.";
        }
    }

    async function uploadPicture(event: Event) {
        if (!user) return;

        const files = (event.target as HTMLInputElement).files;
        if (!files?.length) return;

        uploading = true;
        errorMessage = "";
        successMessage = "";

        try {
            const updated = await uploadUserPicture(BACKEND_API_URL, user.id, files[0]);
            user = updated;
            picture = updated.picture ?? "";
            localStorage.setItem("kanban-user", JSON.stringify(updated));
            successMessage = "Picture uploaded.";
        } catch {
            errorMessage = "Unable to upload picture.";
        } finally {
            uploading = false;
            if (pictureInput) pictureInput.value = "";
        }
    }

    async function deletePicture() {
        if (!user || !window.confirm("Remove your profile picture?")) return;

        uploading = true;
        errorMessage = "";
        successMessage = "";

        try {
            const updated = await deleteUserPicture(BACKEND_API_URL, user.id);
            user = updated;
            picture = "";
            localStorage.setItem("kanban-user", JSON.stringify(updated));
            successMessage = "Picture removed.";
        } catch {
            errorMessage = "Unable to remove picture.";
        } finally {
            uploading = false;
        }
    }
</script>

<svelte:head>
    <title>User profile · John's Kanban</title>
</svelte:head>

<main class="auth-page profile-page">
    {#if user}
        <form class="auth-card profile-card" on:submit|preventDefault={() => void saveProfile()}>
            <a class="back-link" href="/">← Back to board</a>
            <h1>User profile</h1>

            {#if picture}
                <img class="profile-avatar" src={picture} alt="Profile" />
            {:else}
                <div class="profile-avatar profile-avatar-placeholder">
                    {name.trim().charAt(0).toUpperCase() || "?"}
                </div>
            {/if}

            <label>
                Name
                <input bind:value={name} autocomplete="username" required />
            </label>

            <label>
                New password
                <input bind:value={password} type="password" autocomplete="new-password" />
            </label>

            <label>
                Confirm password
                <input bind:value={confirmPassword} type="password" autocomplete="new-password" />
            </label>

            <label>
                Profile picture
                <input
                    type="file"
                    accept="image/*"
                    on:change={uploadPicture}
                    bind:this={pictureInput}
                />
            </label>

            {#if errorMessage}
                <p class="auth-error" role="alert">{errorMessage}</p>
            {/if}
            {#if successMessage}
                <p class="auth-success" role="status">{successMessage}</p>
            {/if}

            <button type="submit" class="auth-primary">Save profile</button>
            <button type="button" class="auth-secondary" on:click={() => void logout()}>
                Logout
            </button>
            <button type="button" class="auth-danger" on:click={() => void removeAccount()}>
                Delete account
            </button>

            {#if picture}
                <button
                    type="button"
                    class="auth-danger"
                    on:click={deletePicture}
                    disabled={uploading}
                >
                    {uploading ? "Removing..." : "Remove picture"}
                </button>
            {/if}
        </form>
    {/if}
</main>
