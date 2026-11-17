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

# Устанавливаем зависимости
RUN npm ci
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
