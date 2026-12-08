import adapter from '@sveltejs/adapter-static';
import { sveltekit } from '@sveltejs/kit/vite';
import { defineConfig } from 'vite';

export default defineConfig({
	plugins: [sveltekit({
		alias: {
			'$lib': 'src/lib'
		},
		adapter: adapter({
			pages: 'build',
			assets: 'build',
			fallback: 'index.html',
			precompress: false,
			strict: true
		})
	})],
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
		allowedHosts: ['localhost', '127.0.0.1', '0.0.0.0'],
		proxy: {
			'/api': 'http://localhost:8080',
			'/uploads': 'http://localhost:8080'
		},
	},
	optimizeDeps: {
		include: []
	}
});
