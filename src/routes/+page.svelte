<script lang="ts">
    import { onMount } from 'svelte';
    import { invoke } from '@tauri-apps/api/core';
    import { listen } from '@tauri-apps/api/event';
    import { dndzone } from 'svelte-dnd-action';
    import '../app.css';

    // Statusvariablen für den REST-Sync
    let statusMessage = 'Bereit.';
    let isSyncing = false;

    // Felder für neue Tasks
    let newTaskTitle = '';
    let newTaskContent = '';

    // Spalten-Struktur für das Board
    let columns = {
        ToDo: { id: 'ToDo', name: 'Zu erledigen', items: [] },
        InProgress: { id: 'InProgress', name: 'In Arbeit', items: [] },
        Done: { id: 'Done', name: 'Erledigt', items: [] }
    };

    onMount(async () => {
        // 1. Kaltstart: Bereits existierende lokale Tasks von Festplatte laden
        await loadLocalTasks();

        // 2. Auf automatische Hintergrund-Updates vom REST-Server hören
        // Hört auf das Event 'git-tasks-refresh', das wir in der main.rs emitten
        const unlisten = await listen('git-tasks-refresh', (event) => {
            const allTasks: any = event.payload;
            distributeTasks(allTasks);
            statusMessage = "Board automatisch mit Server synchronisiert!";
        });

        return () => { unlisten(); };
    });

    // Hilfsfunktion zum Laden der lokalen Daten von der Festplatte
    async function loadLocalTasks() {
        try {
            const tasks: any[] = await invoke('get_all_tasks');
            distributeTasks(tasks);
        } catch (e) {
            statusMessage = `Ladefehler: ${e}`;
        }
    }

    // Verteilt ein flaches Task-Array auf die 3 Spalten
    function distributeTasks(taskList: any[]) {
        columns.ToDo.items = [];
        columns.InProgress.items = [];
        columns.Done.items = [];
        taskList.forEach(t => {
            if (columns[t.status]) columns[t.status].items.push(t);
        });
        columns = columns;
    }

    // Aktualisiert oder fügt einen einzelnen Task im UI ein (für schnelles Feedback)
    function applyTaskUpdateToUI(task: any) {
        Object.keys(columns).forEach(key => {
            columns[key].items = columns[key].items.filter(item => item.id !== task.id);
        });
        columns[task.status].items.push(task);
        columns = columns;
    }

    // Task lokal erstellen und per HTTP POST hochladen
    async function createTask() {
        if (!newTaskTitle.trim()) return;

        const task = {
            id: `task-${Date.now()}`, // Eindeutige ID generieren
            title: newTaskTitle,
            status: 'ToDo',
            // 'priority' entfernt, da es im Rust-Struct nicht existiert
            markdown_content: newTaskContent
        };

        try {
            applyTaskUpdateToUI(task); // Sofort ins UI zeichnen (Instant-Feedback)
            await invoke('update_task_from_ui', { task });
            newTaskTitle = '';
            newTaskContent = '';
            statusMessage = 'Task gespeichert und an Server übertragen!';
        } catch (e) {
            statusMessage = `Fehler beim Erstellen: ${e}`;
        }
    }

    // Manueller Sync-Button (Triggert HTTP GET)
    async function manuallySync() {
        isSyncing = true;
        statusMessage = "Synchronisiere mit Server...";
        try {
            const freshTasks: any[] = await invoke('trigger_manual_sync');
            distributeTasks(freshTasks);
            statusMessage = "Erfolgreich synchronisiert!";
        } catch (e) {
            statusMessage = `Sync-Fehler: ${e}`;
        } finally {
            isSyncing = false;
        }
    }

    // Drag & Drop Handler
    function handleDndConsider(columnId: string, e: CustomEvent) {
        columns[columnId].items = e.detail.items;
    }

    async function handleDndFinalize(columnId: string, e: CustomEvent) {
        columns[columnId].items = e.detail.items;
        columns = columns;

        const triggeredId = e.detail.info.triggerId;
        const task = columns[columnId].items.find(item => item.id === triggeredId);
        
        if (task && task.status !== columnId) {
            task.status = columnId; // Neuen Status zuweisen
            statusMessage = "Verschiebe Karte & synce...";
            try {
                await invoke('update_task_from_ui', { task }); // In Rust speichern & per HTTP senden
            } catch (e) {
                statusMessage = `Sync-Fehler bei Verschiebung: ${e}`;
            }
        }
    }
</script>

<main class="app">
    <header class="app-header">
        <div class="title-zone">
            <h1>IronMD Board 🛠️</h1>
            <p class="status"><strong>Status:</strong> {statusMessage}</p>
        </div>
        <div class="sync-panel">
            <button class="btn-sync" disabled={isSyncing} on:click={manuallySync}>
                {isSyncing ? 'Synchronisiere...' : 'Jetzt synchronisieren 🔄'}
            </button>
        </div>
    </header>

    <section class="task-creator">
        <h3>Neuen Task anlegen</h3>
        <div class="form-row">
            <input type="text" class="input-title" bind:value={newTaskTitle} placeholder="Titel..." />
            <textarea class="textarea-content" bind:value={newTaskContent} placeholder="Markdown Inhalt..."></textarea>
            <button class="btn-create" on:click={createTask}>Hinzufügen</button>
        </div>
    </section>

    <div class="board">
        {#each Object.keys(columns) as colKey}
            <div class="column">
                <h2>{columns[colKey].name} <span class="counter">{columns[colKey].items.length}</span></h2>
                <div 
                    class="dropzone"
                    use:dndzone={{ items: columns[colKey].items, flipDurationMs: 200, type: 'tasks' }}
                    on:consider={(e) => handleDndConsider(colKey, e)}
                    on:finalize={(e) => handleDndFinalize(colKey, e)}
                >
                    {#each columns[colKey].items as item (item.id)}
                        <div class="card">
                            <h4>{item.title}</h4>
                            {#if item.markdown_content}
                                <p class="desc">{item.markdown_content}</p>
                            {/if}
                        </div>
                    {/each}
                </div>
            </div>
        {/each}
    </div>
</main>