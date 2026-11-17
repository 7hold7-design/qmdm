import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'

export default defineConfig({
  plugins: [react(), tailwindcss()],
  resolve: {
    // КРИТИЧНО: заставляет все импорты React идти в одну копию
    dedupe: ['react', 'react-dom', 'react-router'],
  },
  server: {
    port: 3000,
    host: '0.0.0.0',
    proxy: {
      '/api': {
        target: 'http://192.168.92.128:8080',
        changeOrigin: true,
        secure: false,
        rewrite: (path) => path,
        configure: (proxy) => {
          proxy.on('proxyReq', (proxyReq, req) => {
            console.log('Proxying:', req.method, req.url, '->', proxyReq.path)
          })
        }
      }
    }
  },
  preview: {
    port: 3000,
    host: '0.0.0.0',
  },
  build: {
    chunkSizeWarningLimit: 600,
  },
  optimizeDeps: {
    force: true // Это заставит Vite полностью пересобирать кэш Recharts и Router при каждом билде
  }
})
