<script lang="ts">
    import { onMount } from 'svelte';
    import { invoke } from '@tauri-apps/api/core';
    import { listen } from '@tauri-apps/api/event';
    import { dndzone } from 'svelte-dnd-action';
    import '../app.css';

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

    // Server URL
    let server_url = 'localhost:8080'

    onMount(async () => {
        // 1. Kaltstart: Bereits existierende lokale Tasks von Festplatte laden
        await loadLocalTasks();

        // 2. Auf automatische Hintergrund-Updates vom REST-Server hören
        // Hört auf das Event 'git-tasks-refresh', das wir in der main.rs emitten
        const unlisten = await listen('git-tasks-refresh', (event) => {
            const allTasks: any = event.payload;
            distributeTasks(allTasks);
        });

        return () => { unlisten(); };
    });

    // Hilfsfunktion zum Laden der lokalen Daten von der Festplatte
    async function loadLocalTasks() {
        try {
            const tasks: any[] = await invoke('get_all_tasks');
            distributeTasks(tasks);
        } catch (e) {
            console.error("Error on loading local Tasks",e);
        }
    }

    // Verteilt ein flaches Task-Array auf die 3 Spalten
    function distributeTasks(taskList: any[]) {
        columns.ToDo.items = [];
        columns.InProgress.items = [];
        columns.Done.items = [];
        taskList.forEach(t => {
            // Normalisiere den Status
            let normalizedStatus = t.status;
            if (typeof t.status === 'object') {
                // Falls Status ein Objekt ist (z.B. {ToDo: null}), extrahiere den Key
                normalizedStatus = Object.keys(t.status)[0];
            }
            console.log(`Task "${t.title}" has status "${normalizedStatus}" (original: ${JSON.stringify(t.status)})`);
            
            if (columns[normalizedStatus]) {
                t.status = normalizedStatus; // Speichere den normalisierten Status
                columns[normalizedStatus].items.push(t);
                console.log(`✓ Task "${t.title}" added to column "${normalizedStatus}"`);
            } else {
                console.warn(`⚠️ Unknown status "${normalizedStatus}" for task "${t.title}". Available: ${Object.keys(columns)}`);
            }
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
        console.log(columns);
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
        } catch (e) {

        }
    }

    // Manueller Sync-Button (Triggert HTTP GET)
    async function manuallySync() {
        isSyncing = true;
        try {
            await invoke('update_server_url', { serverUrl: server_url });
            const freshTasks: any[] = await invoke('trigger_manual_sync');
            distributeTasks(freshTasks);
        } catch (e) {
        } finally {
            isSyncing = false;
        }
    }

    // Drag & Drop Handler for consider event
    function handleDndConsider(columnId: string, e: CustomEvent) {
        console.log("consider event on column:", columnId);
        columns[columnId].items = e.detail.items;
    }

    // Drag & Drop Handler for finalize event
    async function handleDndFinalize(columnId: string, e: CustomEvent) {
        console.log("finalize event on column:", columnId);
        columns[columnId].items = e.detail.items;
        columns = columns; // Trigger reactivity

        const triggeredId = e.detail.info.id;
        console.log("Triggered item ID:", e);
        
        // Find the task that was moved
        const task = columns[columnId].items.find(item => item.id === triggeredId);
        
        if (task) {
            console.log("Task found:", task.title, "Current status:", task.status, "New column:", columnId);
            
            if (task.status !== columnId) {
                console.log("Status changed from", task.status, "to", columnId);
                task.status = columnId;
                
                try {
                    await invoke('update_task_from_ui', { task });
                    console.log("✓ Task saved with new status");
                } catch (e) {
                    console.error("❌ Error saving task:", e);
                }
            }
        } else {
            console.warn("Task not found with ID:", triggeredId);
        }
    }

    const handleConsider = (columnId: string) => (e: CustomEvent) => {
        handleDndConsider(columnId, e);
    }

    const handleFinalize = (columnId: string) => (e: CustomEvent) => {
        handleDndFinalize(columnId, e);
    } 

</script>

<main class="app">
    <header class="app-header">
        <div class="title-zone">
            <h1>IronMD Board</h1>
        </div>
        <div class="sync-panel">
            <p>Sync Server URL</p>
            <textarea bind:value={server_url} placeholder="192.168.178.139:8080"></textarea>
            <button class="btn-sync" disabled={isSyncing} on:click={manuallySync}>
                {isSyncing ? 'Syncing...' : 'Sync now'}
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
                    on:consider={handleConsider(colKey)}
                    on:finalize={handleFinalize(colKey)}
                >
                    {#each columns[colKey].items as item (item.id)}
                        <div class="card">
                            <h4>{item.title}</h4>
                        </div>
                    {/each}
                </div>
            </div>
        {/each}
    </div>
</main>