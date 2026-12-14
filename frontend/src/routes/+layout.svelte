<script lang="ts">
	import favicon from '$lib/assets/favicon.svg';
	import { DEMO_MODE, resetDemoData } from '$lib/demo';

	let { children } = $props();
</script>

<svelte:head>
	<link rel="icon" href={favicon} />
</svelte:head>

{#if DEMO_MODE}
	<div class="demo-banner" role="status">
		<span>
			<strong>Live demo:</strong> no real backend — your changes are stored only in
			this browser (localStorage).
		</span>
		<button type="button" class="btn-cancel demo-reset" onclick={resetDemoData}>
			Reset demo data
		</button>
	</div>
{/if}

{@render children()}

<style>
	.demo-banner {
		display: flex;
		flex-wrap: wrap;
		gap: 0.5rem 1rem;
		align-items: center;
		justify-content: space-between;
		padding: 0.45rem 1rem;
		background: var(--yellow, #e8c832);
		color: #1a1a1a;
		font-size: 0.875rem;
	}
	.demo-reset {
		padding: 0.2rem 0.6rem;
		font-size: 0.8rem;
	}
</style>
