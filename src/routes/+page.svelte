<script lang="ts">
	import { onMount } from 'svelte';
	import { invoke } from '@tauri-apps/api/core';
	import { listen } from '@tauri-apps/api/event';

	let peerAddressInput = '';
	let statusMessage = 'Bereit.';
	let receivedTasks = [];

	onMount(async () => {
		// Höre auf Live-P2P-Updates aus dem Rust-Hintergrund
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
</script>

<main class="container">
	<h1>IronMD – P2P Kanban</h1>
	<p class="status">Status: {statusMessage}</p>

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

<style>
	:global(body) {
		font-family: system-ui, sans-serif;
		background: #1e1e2e;
		color: #cdd6f4;
		padding: 2rem;
	}
	.container { max-width: 800px; margin: 0 auto; }
	.status { background: #313244; padding: 0.5rem; border-radius: 4px; color: #a6e3a1; }
	section { background: #181825; padding: 1.5rem; border-radius: 8px; margin-bottom: 1.5rem; }
	input { width: 60%; padding: 0.5rem; background: #313244; border: 1px solid #45475a; color: white; border-radius: 4px; }
	button { padding: 0.5rem 1rem; background: #89b4fa; color: #11111b; border: none; border-radius: 4px; cursor: pointer; font-weight: bold; }
	button.btn-primary { background: #a6e3a1; }
	.card { background: #313244; padding: 1rem; border-radius: 6px; margin-top: 1rem; border-left: 4px solid #f38ba8; }
	.badge { background: #f38ba8; color: #11111b; padding: 0.2rem 0.5rem; border-radius: 4px; }
	pre { background: #11111b; padding: 0.5rem; border-radius: 4px; color: #fab387; }
</style>