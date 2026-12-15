import { defineConfig } from 'vite';

const backend = 'http://127.0.0.1:8081';

export default defineConfig({
  server: {
    strictPort: true,
    proxy: {
      '^/(admin|users)/(session|logout)$': backend,
      '/oauth2': backend,
      '/login/oauth2': backend,
      '/auth': backend,
      '/portal': backend,
      '/acessos': backend,
      '/pessoas': backend,
      '/ciclos': backend,
      '/agendamentos': backend,
    },
  },
});
