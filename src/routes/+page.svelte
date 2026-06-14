<script lang="ts">
    import { onMount } from 'svelte';
    import { invoke } from '@tauri-apps/api/core';
    import { listen } from '@tauri-apps/api/event';
    import { dndzone } from 'svelte-dnd-action';
    import '../app.css';

    // P2P Verbindungsdaten
    let localPeerAddress = 'Lade Adresse...';
    let targetPeerAddress = '';
    let statusMessage = 'Bereit.';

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
        // 1. Eigene P2P-Adresse aus Rust abfragen für die UI
        try {
            localPeerAddress = await invoke('get_local_peer_info');
        } catch (e) {
            localPeerAddress = 'Fehler beim Abrufen';
        }

        // 2. Bereits existierende lokale Tasks von Festplatte laden
        try {
            const tasks: any[] = await invoke('get_all_tasks');
            distributeTasks(tasks);
        } catch (e) {
            statusMessage = `Ladefehler: ${e}`;
        }

        // 3. Auf P2P-Live-Updates von Peers hören
        const unlisten = await listen('p2p-task-update', (event) => {
            const updatedTask: any = event.payload;
            applyTaskUpdateToUI(updatedTask);
            statusMessage = `Task '${updatedTask.title}' via P2P aktualisiert!`;
        });

        return () => { unlisten(); };
    });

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

    // Aktualisiert oder fügt einen einzelnen Task in die richtige Spalte ein
    function applyTaskUpdateToUI(task: any) {
        Object.keys(columns).forEach(key => {
            columns[key].items = columns[key].items.filter(item => item.id !== task.id);
        });
        columns[task.status].items.push(task);
        columns = columns;
    }

    // Task lokal erstellen und ins P2P-Netzwerk jagen
    async function createTask() {
        if (!newTaskTitle.trim()) return;

        const task = {
            id: `task-${Date.now()}`, // Eindeutige ID generieren
            title: newTaskTitle,
            status: 'ToDo',
			priority: 'Normal',
            markdown_content: newTaskContent
        };

        try {
            await invoke('update_task_from_ui', { task });
            applyTaskUpdateToUI(task); // Direkt ins UI zeichnen
            newTaskTitle = '';
            newTaskContent = '';
            statusMessage = 'Task erfolgreich erstellt und gefunkt!';
        } catch (e) {
            statusMessage = `Fehler beim Erstellen: ${e}`;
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
            await invoke('update_task_from_ui', { task }); // In Rust speichern & via P2P senden
        }
    }

    async function connectPeer() {
        try {
            statusMessage = 'Wähle Peer an...';
            await invoke('connect_to_peer', { address: targetPeerAddress });
            statusMessage = 'Verbindungsanforderung gesendet.';
        } catch (e) {
            statusMessage = `Verbindungsfehler: ${e}`;
        }
    }
</script>

<main class="app">
    <header class="app-header">
        <div class="title-zone">
            <h1>IronMD Dezentral 🌌</h1>
            <p class="status"><strong>Status:</strong> {statusMessage}</p>
        </div>
        <div class="p2p-panel">
            <div class="info-row">
                <span>Deine Adresse:</span>
                <input type="text" readonly value={localPeerAddress} on:click={(e) => e.target.select()} />
            </div>
            <div class="connect-row">
                <input type="text" bind:value={targetPeerAddress} placeholder="Peer Multiaddr eingeben..." />
                <button on:click={connectPeer}>Connect</button>
            </div>
        </div>
    </header>

    <section class="task-creator">
        <h3>Neuen Task anlegen</h3>
        <div class="form-row">
            <input type="text" class="input-title" bind:value={newTaskTitle} placeholder="Titel..." />
            <textarea class="textarea-content" bind:value={newTaskContent} placeholder="Markdown Inhalt..."></textarea>
            <button class="btn-create" on:click={createTask}>Hinzufügen & Senden</button>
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