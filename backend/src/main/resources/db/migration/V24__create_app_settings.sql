-- Настройки панели QMDM, изменяемые из UI (runtime).
--
-- Контекст: URL тайлов карты ранее задавался на СБОРКЕ frontend
-- (build-arg `VITE_MAP_TILES_URL` → инлайнится в бандл Vite), из-за чего смена
-- источника карт требовала пересборки образа. Теперь эти параметры хранятся в БД
-- и меняются в разделе «Настройки» панели (только ADMIN).
--
-- Секретов здесь быть не должно: таблица предназначена для НЕсекретных параметров
-- отображения (см. .clinerules/04-security-mdm.md §4).

CREATE TABLE IF NOT EXISTS app_settings (
    key         VARCHAR(128) PRIMARY KEY,
    value       TEXT,
    description VARCHAR(255),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);

COMMENT ON TABLE  app_settings IS 'Несекретные настройки панели, изменяемые из UI (runtime)';
COMMENT ON COLUMN app_settings.key   IS 'Ключ настройки (например, map.tiles.url)';
COMMENT ON COLUMN app_settings.value IS 'Значение (текст). Секреты здесь не хранятся';

-- Источник тайлов по умолчанию — ВНЕШНИЙ публичный тайлсервер OpenStreetMap.
-- Хранится ШАБЛОН URL целиком (с {z}/{x}/{y}), поэтому поддерживаются любые источники:
--   OSM:        https://tile.openstreetmap.org/{z}/{x}/{y}.png
--   TileServer: https://maps.qrity.kz/styles/basic/{z}/{x}/{y}.png
-- ON CONFLICT DO NOTHING — чтобы повторный прогон не перетирал выбор администратора.
INSERT INTO app_settings (key, value, description) VALUES
    ('map.tiles.url',
     'https://tile.openstreetmap.org/{z}/{x}/{y}.png',
     'Шаблон URL растровых тайлов карты ({z}/{x}/{y}); по умолчанию — внешний OpenStreetMap'),
    ('map.tiles.maxNativeZoom',
     '19',
     'Натуральный максимальный зум источника тайлов (выше — тайлы растягиваются)'),
    ('map.tiles.attribution',
     '&copy; OpenStreetMap contributors',
     'Атрибуция источника тайлов (требование лицензии ODbL для данных OSM)')
ON CONFLICT (key) DO NOTHING;
