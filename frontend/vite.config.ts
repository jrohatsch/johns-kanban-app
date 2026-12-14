import adapter from '@sveltejs/adapter-static';
import { sveltekit } from '@sveltejs/kit/vite';
import { defineConfig } from 'vite';

const basePath =
	(globalThis as unknown as { process?: { env: Record<string, string | undefined> } }).process?.env.BASE_PATH || '';

export default defineConfig({
	plugins: [sveltekit({
		alias: {
			'$lib': 'src/lib'
		},
		// GitHub Pages project sites live under /<repo>/; the Pages workflow
		// sets BASE_PATH accordingly. Empty for Docker/local builds.
		paths: {
			base: basePath as '' | `/${string}`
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
