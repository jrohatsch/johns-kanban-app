<script lang="ts">
	import { onMount } from 'svelte';
	import { invoke } from '@tauri-apps/api/core';
	import { listen } from '@tauri-apps/api/event';
	import '../app.css';

	let peerAddressInput = '';
	let statusMessage = 'Bereit.';
	let receivedTasks : any[] = [];
	let localPeerId = '...';

	onMount(async () => {
		// listen for task updates
		const unlisten = await listen('p2p-task-update', (event) => {
			const task = event.payload;
			
			const index = receivedTasks.findIndex(t => t.id === task.id);
			if (index !== -1) {
				receivedTasks[index] = task;
			} else {
				receivedTasks = [...receivedTasks, task];
			}
			statusMessage = `Task '${task.title}' empfangen!`;
		});

		return () => { unlisten(); };
	});

	async function connectPeer() {
		try {
			statusMessage = `Verbinde...`;
			await invoke('connect_to_peer', { address: peerAddressInput });
			statusMessage = `Verbindungsbefehl an Rust gesendet.`;
		} catch (err) {
			statusMessage = `Fehler: ${err}`;
		}
	}

	async function sendTestUpdate() {
		const testTask = {
			id: "task-99",
			title: "Aus SvelteKit gesendet!",
			status: "ToDo",
			priority: "Normal",
			markdown_content: "# Hello from SvelteKit\nDas hier fliegt jetzt ins P2P-Netz."
		};

		try {
			await invoke('update_task_from_ui', { task: testTask });
			statusMessage = "➔ An P2P-Netzwerk übergeben!";
		} catch (err) {
			statusMessage = `Fehler: ${err}`;
		}
	}

	async function fetchLocalPeerInfo() {
		try {
			const info: any = await invoke('get_local_peer_info');
			localPeerId = info;
		} catch (err) {
			statusMessage = `Fehler beim Abrufen der Peer-Info: ${err}`;
		}
	}
</script>

<main class="container">
	<h1>IronMD – P2P Kanban</h1>
	<p class="status">Status: {statusMessage}</p>

	<section>
		<button on:click={fetchLocalPeerInfo}>Fetch Local Peer Info</button>
		<p>Your Peer ID and Address: {localPeerId}</p>
	</section>

	<section class="p2p-actions">
		<h3>1. Mit Peer verbinden</h3>
		<input type="text" bind:value={peerAddressInput} placeholder="/ip4/127.0.0.1/tcp/..." />
		<button on:click={connectPeer}>Verbinden</button>
	</section>

	<section class="kanban-actions">
		<h3>2. Aktion ausführen</h3>
		<button on:click={sendTestUpdate} class="btn-primary">
			Simuliere Task-Änderung (P2P Senden)
		</button>
	</section>

	<section class="task-list">
		<h3>Empfangene Tasks:</h3>
		{#if receivedTasks.length === 0}
			<p>Warte auf P2P-Daten...</p>
		{:else}
			{#each receivedTasks as task}
				<div class="card">
					<h4>{task.title} <span class="badge">{task.status}</span></h4>
					<p><strong>Priorität:</strong> {task.priority}</p>
					<pre>{task.markdown_content}</pre>
				</div>
			{/each}
		{/if}
	</section>
</main>