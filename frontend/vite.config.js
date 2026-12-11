import { defineConfig } from 'vite';

const backend = 'http://127.0.0.1:8081';

export default defineConfig({
  server: {
    strictPort: true,
    proxy: {
      '/pessoas': backend,
      '/ciclos': backend,
      '/agendamentos': backend,
    },
  },
});
