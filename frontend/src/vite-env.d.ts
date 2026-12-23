/// <reference types="vite/client" />

/**
 * Версия продукта (SemVer), инжектится Vite из version.properties
 * (см. frontend/vite.config.ts, memory-bank/adr-028-product-versioning.md).
 */
declare const __APP_VERSION__: string

interface ImportMetaEnv {
  readonly VITE_API_URL: string
}

interface ImportMeta {
  readonly env: ImportMetaEnv
}
