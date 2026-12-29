import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import { viteSingleFile } from 'vite-plugin-singlefile';

// One self-contained file, so the demo can be hosted anywhere static.
export default defineConfig({ base: './', plugins: [react(), viteSingleFile()] });
