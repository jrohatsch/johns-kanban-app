import { sveltekit } from '@sveltejs/kit/vite';
import { defineConfig } from 'vite';

export default defineConfig({
	plugins: [sveltekit()],
	css: {
		devSourcemap: true
	},
	server: {
		middlewareMode: false,
		hmr: {
			protocol: 'ws',
			host: '127.0.0.1',
			port: 5173
		},
		allowedHosts: ['localhost', '127.0.0.1', '0.0.0.0']
	},
	optimizeDeps: {
		include: []
	}
});
