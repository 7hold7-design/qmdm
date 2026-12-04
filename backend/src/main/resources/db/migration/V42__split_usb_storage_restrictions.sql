-- Разделение «Блокировки USB диска» на два ограничения каталога (V42).
--
-- КОНТЕКСТ: панельный тумблер «Блокировка USB диска» (configurations.usb_storage) ставил на
-- устройстве СРАЗУ ДВА ограничения (DISALLOW_USB_FILE_TRANSFER + DISALLOW_MOUNT_PHYSICAL_MEDIA).
-- Он убран из панели: теперь администратор управляет ими по отдельности чекбоксами каталога
-- «Ограничения устройства (Android)» (restrictions = no_usb_file_transfer / no_physical_media).
-- Клиент больше не вызывает lockUsbStorage(usb_storage) — оба ограничения применяются штатным
-- CSV-путём (RestrictionPolicy). Значение usb_storage сервер выводит из restrictions при
-- сохранении (ConfigurationService) — для старых APK и compliance.
--
-- ЗАЧЕМ МИГРАЦИЯ: у конфигураций, где USB был реально запрещён (usb_storage = TRUE), этих
-- ключей в restrictions ещё нет. Без переноса защита молча пропала бы: старый тумблер больше
-- не отправляет ограничения, а в каталоге оба чекбокса оказались бы сняты.
--
-- БЕЗОПАСНОСТЬ: только данные, без DDL. Идемпотентно (повторный прогон ничего не меняет),
-- затрагивает лишь строки usb_storage = TRUE. no_safe_boot намеренно НЕ трогаем
-- (решение владельца: по умолчанию выключено, включается администратором вручную).

UPDATE configurations
SET restrictions = trim(both ',' from concat_ws(',',
        nullif(trim(coalesce(restrictions, '')), ''),
        CASE WHEN coalesce(restrictions, '') NOT LIKE '%no_usb_file_transfer%'
             THEN 'no_usb_file_transfer' END,
        CASE WHEN coalesce(restrictions, '') NOT LIKE '%no_physical_media%'
             THEN 'no_physical_media' END))
WHERE usb_storage IS TRUE;

COMMENT ON COLUMN configurations.usb_storage IS
    'Производное от restrictions (V42): TRUE, если включено no_usb_file_transfer или '
    'no_physical_media. Управляется каталогом «Ограничения устройства (Android)», '
    'отдельного тумблера в панели нет. Нужно для старых APK и compliance (usbStorageBlocked).';
