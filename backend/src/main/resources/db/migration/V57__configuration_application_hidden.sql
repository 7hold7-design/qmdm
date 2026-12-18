-- Скрытие приложения на устройстве через DevicePolicyManager.setApplicationHidden (V57).
--
-- Контекст: системные приложения (Samsung Daily = com.samsung.android.app.spage, Bixby,
-- Samsung Free и др.) удалить нельзя (remove=true не срабатывает), поэтому единственный
-- способ убрать их из киоска — скрыть под Device Owner. Механизм применим и к обычным
-- приложениям.
--
-- БЕЗОПАСНОСТЬ И СОВМЕСТИМОСТЬ: колонка NULLABLE, значение NULL/false = «не скрывать»
-- (поведение уже развёрнутых устройств не меняется). Клиент применяет политику обратимо:
-- при снятии отметки приложение возвращается. Инварианты «никогда не скрывать критичные
-- пакеты» (свой пакет, HOME-лаунчер, клавиатура, SystemUI, GSF, установщик, Настройки)
-- обеспечиваются на клиенте (util/AppHidePolicy), а не схемой БД.
-- Тип взят явно (BOOLEAN): Hibernate работает с ddl-auto: validate и сверяет тип колонки.

ALTER TABLE configuration_applications
    ADD COLUMN IF NOT EXISTS hidden BOOLEAN;

COMMENT ON COLUMN configuration_applications.hidden IS
    'Скрыть приложение на устройстве под Device Owner (setApplicationHidden). NULL/false — не скрывать';
