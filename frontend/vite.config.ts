import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '');

  return {
    plugins: [react()],
    server: {
      fs: {
        deny: [
          '.env',
          '.env.*',
          '**/*.env',
          '**/*.{crt,pem,key,p12,jks}',
          '**/.git/**',
          '**/.local/**',
        ],
      },
      host: '127.0.0.1',
      port: 5173,
      strictPort: true,
      proxy: {
        '/api': { target: env.BACKEND_URL || 'http://127.0.0.1:8080' },
      },
    },
    preview: { host: '127.0.0.1', port: 4173, strictPort: true },
    css: { modules: { localsConvention: 'camelCaseOnly' } },
  };
});
