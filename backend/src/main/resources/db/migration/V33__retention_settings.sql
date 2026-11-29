-- Единый раздел политик хранения телеметрии (ретеншен).
--
-- Контекст: сроки хранения телеметрии были разбросаны — часть на конфигурации
-- (configurations.log_retention_days, detailed_info_retention_days), часть глобально
-- (alerts.retention.days, artifacts.retention.days, remote.session.retention.days).
-- При этом два журнала вообще НЕ ротировались и росли бесконечно:
--   * audit_log      — журнал действий администратора (требование безопасности §7);
--   * push_history   — история push-сообщений.
-- Геолокация же брала срок у ЧУЖОГО поля (detailed_info_retention_days): правка
-- retention подробной информации молча меняла срок хранения координат.
--
-- Решение (вариант B): единый раздел «Хранение данных» в app_settings. Значения
-- меняются из UI без пересборки; per-config поля (log/detailed_info) остаются
-- переопределением там, где нужен разброс по парку.
--
-- Безопасный дефолт: 0 — «не удалять автоматически» (лучше не удалить, чем удалить
-- лишнее). Секретов миграция не содержит — только числовые параметры политики.

INSERT INTO app_settings (key, value, description) VALUES
    ('retention.location.days',
     '7',
     'Срок хранения точек геолокации (дни). 0 — не удалять. Ранее брался из detailed_info_retention_days'),
    ('retention.audit.log.days',
     '365',
     'Срок хранения журнала аудита действий администратора (дни). 0 — не удалять. Журнал безопасности — хранить долго'),
    ('retention.push.history.days',
     '90',
     'Срок хранения истории push-сообщений (дни). 0 — не удалять'),
    ('retention.device.log.days',
     '30',
     'Срок хранения удалённых логов устройства по умолчанию (дни). Per-config log_retention_days имеет приоритет'),
    ('retention.detailed.info.days',
     '7',
     'Срок хранения снимков подробной информации по умолчанию (дни). Per-config detailed_info_retention_days имеет приоритет')
ON CONFLICT (key) DO NOTHING;
