/**
 * Deployment base path ("" normally; "/<repo>" on GitHub Pages project
 * sites). Set via VITE_BASE_PATH at build time — the Pages workflow pairs
 * it with BASE_PATH for SvelteKit's own asset URLs. Local/Docker builds
 * leave it unset.
 */
export const base: string = import.meta.env.VITE_BASE_PATH ?? "";
