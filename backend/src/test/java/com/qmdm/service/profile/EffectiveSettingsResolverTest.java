package com.qmdm.service.profile;

import com.qmdm.dto.hmdm.ServerConfig;
import com.qmdm.model.DeviceProfileAssignment.Scope;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Ядро модели профилей: <b>порядок приоритетов и слияние по полям</b>.
 *
 * <p>Проверяются правила, обещанные владельцу: устройство &gt; более глубокая группа &gt;
 * priority внутри уровня &gt; конфигурация; «нет профилей — как было раньше»; мусор в БД
 * не применяется и не портит устройство.
 */
class EffectiveSettingsResolverTest {

    private static EffectiveSettingsResolver.Applicable profile(String id, Scope scope, String targetId,
                                                               int priority, int depth, Map<String, String> settings) {
        return new EffectiveSettingsResolver.Applicable(id, "Профиль " + id, scope, targetId, priority, depth, settings);
    }

    private static Map<String, String> settings(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return map;
    }

    @Test
    @DisplayName("Нет профилей — конфигурация остаётся как есть (обратная совместимость)")
    void noProfilesKeepsConfiguration() {
        ServerConfig config = new ServerConfig();
        config.setKioskScreenOn(false);
        config.setGps(true);
        config.setLocationIntervalSec(60);

        EffectiveSettingsResolver.Result result = EffectiveSettingsResolver.apply(config, List.of());

        assertFalse(result.hasOverrides(), "без профилей переопределений быть не должно");
        assertTrue(result.skippedFields().isEmpty());
        assertEquals(Boolean.FALSE, config.getKioskScreenOn());
        assertEquals(Boolean.TRUE, config.getGps());
        assertEquals(Integer.valueOf(60), config.getLocationIntervalSec());
    }

    @Test
    @DisplayName("Профиль устройства сильнее группового, даже если у группового меньше priority")
    void deviceProfileBeatsGroupProfile() {
        ServerConfig config = new ServerConfig();
        config.setKioskScreenOn(true);

        EffectiveSettingsResolver.Result result = EffectiveSettingsResolver.apply(config, List.of(
                profile("d1", Scope.DEVICE, "device-1", 50, 0, settings("kioskScreenOn", "false")),
                profile("g1", Scope.GROUP, "group-child", 0, 2, settings("kioskScreenOn", "true"))));

        assertEquals(Boolean.FALSE, config.getKioskScreenOn(), "должен победить профиль устройства");
        assertEquals("d1", result.applied().get("kioskScreenOn").profileId());
        assertEquals(Scope.DEVICE, result.applied().get("kioskScreenOn").scope());
    }

    @Test
    @DisplayName("Профиль подгруппы (глубже) сильнее профиля компании")
    void deeperGroupWins() {
        ServerConfig config = new ServerConfig();
        config.setKioskScreenOn(true);

        EffectiveSettingsResolver.Result result = EffectiveSettingsResolver.apply(config, List.of(
                profile("company", Scope.GROUP, "company", 0, 1, settings("kioskScreenOn", "true")),
                profile("project", Scope.GROUP, "project", 0, 2, settings("kioskScreenOn", "false"))));

        assertEquals(Boolean.FALSE, config.getKioskScreenOn(), "профиль вложенного узла сильнее");
        assertEquals("project", result.applied().get("kioskScreenOn").profileId());
    }

    @Test
    @DisplayName("Внутри одного уровня работает priority: 0 сильнее 1")
    void lowerPriorityWinsWithinSameLevel() {
        ServerConfig first = new ServerConfig();
        first.setGps(false);
        EffectiveSettingsResolver.apply(first, List.of(
                profile("a", Scope.GROUP, "grp", 0, 1, settings("gps", "true")),
                profile("b", Scope.GROUP, "grp", 1, 1, settings("gps", "false"))));
        assertEquals(Boolean.TRUE, first.getGps(), "первый в списке (priority=0) сильнее");

        ServerConfig second = new ServerConfig();
        second.setGps(false);
        EffectiveSettingsResolver.apply(second, List.of(
                profile("a", Scope.GROUP, "grp", 1, 1, settings("gps", "true")),
                profile("b", Scope.GROUP, "grp", 0, 1, settings("gps", "false"))));
        assertEquals(Boolean.FALSE, second.getGps(), "перестановка порядка меняет результат");
    }

    @Test
    @DisplayName("При полном равенстве порядок детерминирован (по id профиля)")
    void orderIsDeterministicById() {
        ServerConfig config = new ServerConfig();
        config.setGps(false);
        EffectiveSettingsResolver.apply(config, List.of(
                profile("zzz", Scope.GROUP, "grp", 0, 1, settings("gps", "false")),
                profile("aaa", Scope.GROUP, "grp", 0, 1, settings("gps", "true"))));
        assertEquals(Boolean.TRUE, config.getGps(), "при равенстве приоритетов побеждает меньший id");

        ServerConfig stable = new ServerConfig();
        stable.setGps(false);
        EffectiveSettingsResolver.apply(stable, List.of(
                profile("aaa", Scope.GROUP, "grp", 0, 1, settings("gps", "true")),
                profile("zzz", Scope.GROUP, "grp", 0, 1, settings("gps", "false"))));
        assertEquals(Boolean.TRUE, stable.getGps(), "результат не зависит от порядка во входном списке");
    }

    @Test
    @DisplayName("Слияние по полям: разные профили задают разные поля — применяются оба")
    void fieldsAreMergedAcrossProfiles() {
        ServerConfig config = new ServerConfig();
        config.setGps(false);
        config.setLocationIntervalSec(60);
        config.setBrightness(10);

        EffectiveSettingsResolver.Result result = EffectiveSettingsResolver.apply(config, List.of(
                profile("company", Scope.GROUP, "company", 0, 1,
                        settings("gps", "true", "locationIntervalSec", "120")),
                profile("device", Scope.DEVICE, "device-1", 0, 0,
                        settings("locationIntervalSec", "30"))));

        assertEquals(Boolean.TRUE, config.getGps(), "поле только группового профиля — из группы");
        assertEquals(Integer.valueOf(30), config.getLocationIntervalSec(), "конфликт решён в пользу устройства");
        assertEquals(Integer.valueOf(10), config.getBrightness(), "не заданное никем поле остаётся из конфигурации");
        assertEquals("company", result.applied().get("gps").profileId());
        assertEquals("device", result.applied().get("locationIntervalSec").profileId());
        assertEquals(2, result.applied().size());
    }

    @Test
    @DisplayName("Мусор в БД не применяется: неизвестное поле и значение вне границ попадают в skippedFields")
    void invalidEntriesAreSkipped() {
        ServerConfig config = new ServerConfig();
        config.setGps(false);
        config.setLocationIntervalSec(60);

        EffectiveSettingsResolver.Result result = EffectiveSettingsResolver.apply(config, List.of(
                profile("p1", Scope.GROUP, "grp", 0, 1,
                        settings("noSuchField", "1", "locationIntervalSec", "99999"))));

        assertEquals(Boolean.FALSE, config.getGps(), "неизвестное поле ничего не меняет");
        assertEquals(Integer.valueOf(60), config.getLocationIntervalSec(),
                "значение вне границ не применяется (устройство не должно получить мусор)");
        assertTrue(result.skippedFields().contains("noSuchField"));
        assertTrue(result.skippedFields().contains("locationIntervalSec"));
        assertFalse(result.hasOverrides());
    }

    @Test
    @DisplayName("Пустое значение = «поле не задано»: переопределением не считается")
    void blankValueMeansNotSet() {
        ServerConfig config = new ServerConfig();
        config.setKioskScreenOn(false);

        EffectiveSettingsResolver.Result result = EffectiveSettingsResolver.apply(config, List.of(
                profile("p1", Scope.GROUP, "grp", 0, 1, settings("kioskScreenOn", "  "))));

        assertFalse(result.hasOverrides());
        assertEquals(Boolean.FALSE, config.getKioskScreenOn());
    }

    @Test
    @DisplayName("Значение-выбор приводится к канонической форме (устройство получает ровно то, что ждёт клиент)")
    void enumIsNormalizedOnApply() {
        ServerConfig config = new ServerConfig();

        EffectiveSettingsResolver.apply(config, List.of(
                profile("p1", Scope.GROUP, "grp", 0, 1, settings("wallpaperChangeMode", "both", "kioskMode", "TRUE"))));

        assertEquals("BOTH", config.getWallpaperChangeMode());
        assertEquals(Boolean.TRUE, config.getKioskMode());
    }

    @Test
    @DisplayName("Выключённый набор профилей (пустой список Applicable) не меняет конфигурацию")
    void emptyApplicableListIsNoOp() {
        ServerConfig config = new ServerConfig();
        config.setGps(false);
        EffectiveSettingsResolver.Result result = EffectiveSettingsResolver.apply(config, List.of());
        assertFalse(result.hasOverrides());
        assertNull(result.applied().get("gps"));
    }
}
