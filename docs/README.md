# Qurity MDM — документация (Astro Starlight)

Автономный статический сайт документации Qurity MDM: миграция с Mintlify на
[Astro Starlight](https://starlight.astro.build) + [`starlight-openapi`](https://github.com/HiDeoo/starlight-openapi).

## Структура

| Путь | Назначение |
|---|---|
| `src/content/docs/` | страницы (`.mdx` / `.md`), фронтматтер `title` + `description` |
| `astro.config.mjs` | title/logo/sidebar/plugins (в т.ч. `starlightOpenAPI`) |
| `openapi.yaml` | спецификация OpenAPI 3.1 → интерактивные страницы на `api/openapi/**` |
| `public/` | статические ассеты (favicon, логотипы) |

## Команды

```bash
npm install      # установка зависимостей
npm run dev      # dev-сервер
npm run build    # статическая сборка в dist/
npm run preview  # просмотр собранного сайта
```

Результат сборки — статический сайт в `dist/` (JS/HTML/CSS, без серверного рантайма).


## 🚀 Project Structure

Inside of your Astro + Starlight project, you'll see the following folders and files:

```
.
├── public/
├── src/
│   ├── assets/
│   ├── content/
│   │   └── docs/
│   └── content.config.ts
├── astro.config.mjs
├── package.json
└── tsconfig.json
```

Starlight looks for `.md` or `.mdx` files in the `src/content/docs/` directory. Each file is exposed as a route based on its file name.

Images can be added to `src/assets/` and embedded in Markdown with a relative link.

Static assets, like favicons, can be placed in the `public/` directory.

## 🧞 Commands

All commands are run from the root of the project, from a terminal:

| Command                   | Action                                           |
| :------------------------ | :----------------------------------------------- |
| `npm install`             | Installs dependencies                            |
| `npm run dev`             | Starts local dev server at `localhost:4321`      |
| `npm run build`           | Build your production site to `./dist/`          |
| `npm run preview`         | Preview your build locally, before deploying     |
| `npm run astro ...`       | Run CLI commands like `astro add`, `astro check` |
| `npm run astro -- --help` | Get help using the Astro CLI                     |

## 👀 Want to learn more?

Check out [Starlight’s docs](https://starlight.astro.build/), read [the Astro documentation](https://docs.astro.build), or jump into the [Astro Discord server](https://astro.build/chat).
