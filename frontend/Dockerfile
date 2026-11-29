# Build stage
FROM node:20-alpine AS build

WORKDIR /app

# ВНИМАНИЕ: URL тайлов карты больше НЕ передаётся build-аргументом.
# Источник тайлов задаётся в UI (раздел «Настройки») и хранится в БД (app_settings),
# поэтому смена карты не требует пересборки образа (см. SettingsController).

# Копируем файлы зависимостей
COPY package*.json ./
#COPY postcss.config.js ./
COPY tailwind.config.js ./

# Устанавливаем зависимости.
#
# Почему не просто `npm ci`: на alpine (musl) npm иногда НЕ ставит платформенный
# optional-пакет Tailwind — `@tailwindcss/oxide-linux-x64-musl` (известный баг npm
# с optional-зависимостями, npm/cli#4828). Тогда сборка падает на `npm run build`
# с «Cannot find native binding». Раньше это маскировал кэш слоёв buildkit: пока
# слой установки был закэширован, образ собирался; как только кэш вытесняется,
# сборка ломается (проверено на проде 2026-11-29). Поэтому наличие бинарника
# проверяем сразу и при сбое переустанавливаем зависимости без lock-файла —
# это официальный обход из текста ошибки npm.
RUN npm ci --no-audit --no-fund \
    && (node -e "require('@tailwindcss/oxide')" \
        || (echo "oxide native binding missing - fresh install without lockfile" \
            && rm -rf node_modules package-lock.json \
            && npm install --include=optional --no-audit --no-fund))
#RUN npm install --legacy-peer-deps
#RUN npm install --no-audit --no-fund
# Копируем исходный код
COPY . .

# Собираем приложение
RUN npm run build

# Production stage
FROM nginx:alpine

# Копируем собранные файлы
COPY --from=build /app/dist /usr/share/nginx/html

# Копируем конфигурацию nginx
COPY nginx.conf /etc/nginx/nginx.conf
# Общие маршруты (подключаются директивой include в nginx.conf)
RUN mkdir -p /etc/nginx/conf.d
COPY qmdm_routes.conf /etc/nginx/conf.d/qmdm_routes.conf

# Копируем скрипт для замены переменных
COPY docker-entrypoint.sh /docker-entrypoint.sh
RUN chmod +x /docker-entrypoint.sh

# Убираем проверку nginx, она будет выполнена при запуске

EXPOSE 80 443

ENTRYPOINT ["/docker-entrypoint.sh"]
CMD ["nginx", "-g", "daemon off;"]
