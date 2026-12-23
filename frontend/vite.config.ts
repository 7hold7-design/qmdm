import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import { existsSync, readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { dirname, resolve } from 'node:path'

// Единая версия продукта (SemVer) — единственный источник истины в КОРНЕ репозитория
// (version.properties). Для docker-сборки (context=./frontend, см. docker-compose.yml)
// корень в контекст не попадает → читается зеркало frontend/version.properties.
// Разбор — memory-bank/adr-028-product-versioning.md, бамп — tools/bump-version.ps1.
const projectDir = dirname(fileURLToPath(import.meta.url))
function readProductVersion(): string {
  const candidates = [
    resolve(projectDir, '..', 'version.properties'),
    resolve(projectDir, 'version.properties'),
  ]
  for (const file of candidates) {
    if (existsSync(file)) {
      const match = /^\s*version\s*=\s*(.+?)\s*$/m.exec(readFileSync(file, 'utf8'))
      if (match) {
        const value = match[1].trim()
        if (!/^\d+\.\d+\.\d+$/.test(value)) {
          throw new Error(`Некорректная version в ${file}: '${value}' (ожидается MAJOR.MINOR.PATCH)`)
        }
        return value
      }
    }
  }
  throw new Error('version.properties не найден (ни в корне репозитория, ни в frontend/)')
}
const appVersion = readProductVersion()

export default defineConfig({
  // Инъекция версии продукта в бандл (доступна как __APP_VERSION__ / import в коде панели).
  define: {
    __APP_VERSION__: JSON.stringify(appVersion),
  },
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
    rollupOptions: {
      output: {
        // Разбивка вендоров по чанкам: переиспользование кэша браузера и
        // параллельная загрузка. Страницы и так грузятся лениво (`React.lazy`
        // в App.tsx) — здесь выносим тяжёлые библиотеки, чтобы один чанк не
        // тянул всё сразу. MapLibre остаётся асинхронным (lazy-карта).
        manualChunks(id) {
          const norm = id.replace(/\\/g, '/');
          if (!norm.includes('node_modules/')) return undefined;
          const path = norm.split('node_modules/').pop() ?? '';
          if (path.startsWith('maplibre-gl')) return 'maplibre';
          if (
            path.startsWith('recharts') ||
            path.startsWith('victory-vendor') ||
            path.startsWith('d3-')
          ) {
            return 'charts';
          }
          if (path.startsWith('@tanstack')) return 'query';
          if (path.startsWith('lucide-react')) return 'icons';
          if (path.startsWith('qrcode.react')) return 'qrcode';
          if (path.startsWith('date-fns')) return 'date';
          if (path.startsWith('axios')) return 'axios';
          if (
            path.startsWith('react/') ||
            path.startsWith('react-dom') ||
            path.startsWith('react-router') ||
            path.startsWith('scheduler')
          ) {
            return 'react-vendor';
          }
          return undefined;
        },
      },
    },
  },
  optimizeDeps: {
    force: true // Это заставит Vite полностью пересобирать кэш Recharts и Router при каждом билде
  }
})
