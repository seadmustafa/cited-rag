import react from '@vitejs/plugin-react';
import { defineConfig } from 'vite';
import { viteSingleFile } from 'vite-plugin-singlefile';

const api = process.env.API_URL ?? 'http://localhost:8080';

// Two apps from one source. The demo is one self-contained file that can be hosted anywhere static.
// The mode "keycloak" is the real one, served beside the API.
export default defineConfig(({ mode }) =>
  mode === 'keycloak'
    ? { base: '/', plugins: [react()], build: { target: 'es2024', assetsInlineLimit: 0 }, server: { proxy: { '/api': api } } }
    : { base: './', plugins: [react(), viteSingleFile()], build: { target: 'es2024' } });
