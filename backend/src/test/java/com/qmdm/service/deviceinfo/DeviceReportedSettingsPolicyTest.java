package com.qmdm.service.deviceinfo;

import com.qmdm.dto.hmdm.ApplicationSetting;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты политики «значения настроек приложений, сообщённые устройством» ({@link DeviceReportedSettingsPolicy}).
 *
 * <p>Проверяется ровно то, что отделяет «полезный снимок» от «мусора в {@code devices.info}»:
 * недоверенный клиент может прислать что угодно, а колонка и UI ограничены по формату и объёму.
 * Дефект здесь невидим на устройстве (корректный APK присылает нормальные данные), поэтому
 * инварианты зафиксированы тестами.
 */
class DeviceReportedSettingsPolicyTest {

    private static final long NOW = 1_700_000_000_000L;

    private static ApplicationSetting setting(String pkg, String name, String value, long lastUpdate) {
        ApplicationSetting item = new ApplicationSetting();
        item.setPackageId(pkg);
        item.setName(name);
        item.setValue(value);
        item.setLastUpdate(lastUpdate);
        return item;
    }

    @Test
    @DisplayName("Пустой и null-вход дают пустой список (а не NPE)")
    void emptyInput() {
        assertTrue(DeviceReportedSettingsPolicy.sanitize(null, NOW).isEmpty());
        assertTrue(DeviceReportedSettingsPolicy.sanitize(new ArrayList<>(), NOW).isEmpty());
    }

    @Test
    @DisplayName("Мусорные пакеты и имена отбрасываются, корректная запись остаётся")
    void dropsInvalidIdentifiers() {
        List<ApplicationSetting> input = new ArrayList<>(List.of(
                setting("kz.qurity.mdm.launcher", "proxy", "10.0.0.1:8080", NOW),
                setting("kz.qurity.MDM", "proxy", "x", NOW),             // заглавные буквы
                setting("kz qurity", "proxy", "x", NOW),                 // пробел
                setting("singleword", "proxy", "x", NOW),                // нет точки
                setting("", "proxy", "x", NOW),                          // пусто
                setting("kz.qurity.mdm.launcher", "Location", "x", NOW), // заглавная в имени
                setting("kz.qurity.mdm.launcher", "1abc", "x", NOW),     // начинается с цифры
                setting("kz.qurity.mdm.launcher", "a-b", "x", NOW)       // дефис
        ));
        input.add(null);                                             // null-элемент

        List<ApplicationSetting> result = DeviceReportedSettingsPolicy.sanitize(input, NOW);

        assertEquals(1, result.size(), "должна остаться только корректная запись");
        assertEquals("kz.qurity.mdm.launcher", result.get(0).getPackageId());
        assertEquals("proxy", result.get(0).getName());
    }

    @Test
    @DisplayName("Значение обрезается по лимиту и не содержит управляющих символов (его показывают в UI)")
    void truncatesValueAndStripsControlChars() {
        String longValue = repeat('a', 2000) + "\n\tb";

        List<ApplicationSetting> result = DeviceReportedSettingsPolicy.sanitize(
                List.of(setting("kz.qurity.mdm.launcher", "proxy", longValue, NOW)), NOW);

        String value = result.get(0).getValue();
        assertTrue(value.length() <= DeviceReportedSettingsPolicy.MAX_VALUE_LENGTH,
                "длина значения не должна превышать лимит");
        assertTrue(value.chars().noneMatch(Character::isISOControl),
                "управляющих символов быть не должно");
    }

    private static String repeat(char c, int times) {
        StringBuilder sb = new StringBuilder(times);
        for (int i = 0; i < times; i++) {
            sb.append(c);
        }
        return sb.toString();
    }

    @Test
    @DisplayName("null-значение превращается в пустую строку (UI не должен видеть null)")
    void nullValueBecomesEmptyString() {
        List<ApplicationSetting> result = DeviceReportedSettingsPolicy.sanitize(
                List.of(setting("kz.qurity.mdm.launcher", "proxy", null, NOW)), NOW);

        assertEquals("", result.get(0).getValue());
    }

    @Test
    @DisplayName("Время от устройства клампится: отрицательное -> 0, будущее -> now + сутки")
    void clampsLastUpdate() {
        // Пакеты выбраны так, чтобы порядок после сортировки был очевиден (aa < zz):
        // политика возвращает отсортированный список, индексы соответствуют ключам.
        List<ApplicationSetting> result = DeviceReportedSettingsPolicy.sanitize(List.of(
                setting("kz.qurity.zz.two", "flag", "b", NOW + 10L * 24 * 60 * 60 * 1000),
                setting("kz.qurity.aa.one", "proxy", "a", -5L)
        ), NOW);

        assertEquals(0L, result.get(0).getLastUpdate(), "отрицательное время -> 0");
        assertEquals(NOW + 24L * 60 * 60 * 1000, result.get(1).getLastUpdate(),
                "слишком «будущее» время -> граница допустимого опережения");
    }

    @Test
    @DisplayName("Дубликаты по <packageId>.<имя> схлопываются: побеждает запись с бо́льшим lastUpdate")
    void deduplicatesKeepingNewest() {
        List<ApplicationSetting> result = DeviceReportedSettingsPolicy.sanitize(List.of(
                setting("kz.qurity.mdm.launcher", "proxy", "old", NOW - 1000),
                setting("kz.qurity.mdm.launcher", "proxy", "new", NOW)
        ), NOW);

        assertEquals(1, result.size());
        assertEquals("new", result.get(0).getValue());
    }

    @Test
    @DisplayName("Число записей ограничено MAX_ENTRIES (защита колонки devices.info)")
    void limitsEntryCount() {
        List<ApplicationSetting> input = new ArrayList<>();
        for (int i = 0; i <= DeviceReportedSettingsPolicy.MAX_ENTRIES + 50; i++) {
            input.add(setting("kz.qurity.app" + i, "flag", "v", NOW));
        }

        List<ApplicationSetting> result = DeviceReportedSettingsPolicy.sanitize(input, NOW);

        assertEquals(DeviceReportedSettingsPolicy.MAX_ENTRIES, result.size());
    }

    @Test
    @DisplayName("find: находит сообщённое значение по ключу <packageId>.<имя> (и только точное совпадение)")
    void findFindsReportedSetting() {
        List<ApplicationSetting> snapshot = List.of(
                setting("kz.qurity.mdm.launcher", "proxy", "10.0.0.5:8080", NOW),
                setting("kz.qurity.app.one", "flag", "1", NOW));

        assertEquals("10.0.0.5:8080",
                DeviceReportedSettingsPolicy.find(snapshot, "kz.qurity.mdm.launcher", "proxy")
                        .orElseThrow(IllegalStateException::new).getValue());
        assertTrue(DeviceReportedSettingsPolicy.find(snapshot, "kz.qurity.mdm.launcher", "other").isEmpty());
        assertTrue(DeviceReportedSettingsPolicy.find(snapshot, "kz.qurity.other", "proxy").isEmpty());
    }

    @Test
    @DisplayName("find: null-снимок и null-аргументы не роняют (пустой Optional)")
    void findToleratesNulls() {
        assertTrue(DeviceReportedSettingsPolicy.find(null, "kz.qurity.mdm.launcher", "proxy").isEmpty());
        assertTrue(DeviceReportedSettingsPolicy.find(List.of(), null, "proxy").isEmpty());
        assertTrue(DeviceReportedSettingsPolicy.find(List.of(), "kz.qurity.mdm.launcher", null).isEmpty());
    }
    @Test
    @DisplayName("Список отсортирован по ключу (стабильный JSON при каждом отчёте)")
    void sortsByKey() {
        List<ApplicationSetting> result = DeviceReportedSettingsPolicy.sanitize(List.of(
                setting("kz.qurity.zz", "b", "1", NOW),
                setting("kz.qurity.aa", "b", "2", NOW),
                setting("kz.qurity.aa", "a", "3", NOW)
        ), NOW);

        assertEquals("kz.qurity.aa.a", result.get(0).getPackageId() + "." + result.get(0).getName());
        assertEquals("kz.qurity.aa.b", result.get(1).getPackageId() + "." + result.get(1).getName());
        assertEquals("kz.qurity.zz.b", result.get(2).getPackageId() + "." + result.get(2).getName());
    }
}
