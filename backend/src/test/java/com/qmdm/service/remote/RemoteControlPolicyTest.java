package com.qmdm.service.remote;

import com.qmdm.model.RemoteSession;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты политики сессии удалённого управления (G10).
 *
 * <p><b>Почему эти тесты важнее «счастливого пути».</b> Ограничения G10 — не удобство, а
 * политика безопасности MDM ({@code 04-security-mdm.md} §3.1):
 * <ul>
 *   <li>инъекция может нажать любую кнопку в UI устройства (включая необратимые действия) —
 *       поэтому она не должна достаться никому, кроме администратора;</li>
 *   <li>{@code disableScreenshots = true} — <b>запрет администратора</b>, и он не должен
 *       обходиться из панели;</li>
 *   <li>частота кадров ограничена платформой: превышение даёт не «плавнее», а поток отказов.</li>
 * </ul>
 */
class RemoteControlPolicyTest {

    // ================= Допустимость сессии =================

    @Test
    @DisplayName("API 30 и выше: сессия допустима")
    void sessionAllowedOnSupportedApi() {
        assertNull(RemoteControlPolicy.checkSessionAllowed(30, false));
        assertNull(RemoteControlPolicy.checkSessionAllowed(31, false));
        assertNull(RemoteControlPolicy.checkSessionAllowed(34, false));
    }

    @Test
    @DisplayName("API ниже 30: отказ (тихого снимка экрана там нет)")
    void sessionDeniedOnOldApi() {
        assertNotNull(RemoteControlPolicy.checkSessionAllowed(29, false));
        assertNotNull(RemoteControlPolicy.checkSessionAllowed(16, false));
    }

    @Test
    @DisplayName("Неизвестная версия Android: отказ, а не «наверное, сработает»")
    void sessionDeniedWhenApiLevelUnknown() {
        // Устройство ещё не сообщало подробности. Пропустить сессию «на удачу» нельзя:
        // мы бы отправили команду, которая заведомо не выполнится.
        assertNotNull(RemoteControlPolicy.checkSessionAllowed(null, false));
    }

    @Test
    @DisplayName("disableScreenshots=true: отказ (политику админа нельзя обойти из панели)")
    void sessionDeniedWhenScreenshotsForbidden() {
        assertNotNull(RemoteControlPolicy.checkSessionAllowed(31, true));
    }

    @Test
    @DisplayName("Текст отказа про политику отличается от отказа про версию (разные HTTP-коды)")
    void denialReasonsAreDistinguishable() {
        String versionDenial = RemoteControlPolicy.checkSessionAllowed(29, false);
        String policyDenial = RemoteControlPolicy.checkSessionAllowed(31, true);
        assertNotNull(versionDenial);
        assertNotNull(policyDenial);
        // Сервис выбирает код по содержанию («запрещены» → 403, иначе 409), поэтому тексты
        // обязаны различаться — иначе администратор получит неверный код.
        assertTrue(policyDenial.contains("запрещены"));
        assertFalse(versionDenial.contains("запрещены"));
    }

    // ================= Роли: инъекция =================

    @Test
    @DisplayName("Инъекция: только ADMIN — она может выполнить необратимое действие")
    void injectionOnlyForAdmin() {
        assertTrue(RemoteControlPolicy.canInject(true));
        assertFalse(RemoteControlPolicy.canInject(false));
    }

    @Test
    @DisplayName("Просмотр: ADMIN и OPERATOR; VIEWER не подключается к потоку")
    void watchAllowedForAdminAndOperatorOnly() {
        assertTrue(RemoteControlPolicy.canWatch(true, false));
        assertTrue(RemoteControlPolicy.canWatch(false, true));
        assertTrue(RemoteControlPolicy.canWatch(true, true));
        // VIEWER видит живой экран рабочего места — причина отказаться есть, причины разрешить нет.
        assertFalse(RemoteControlPolicy.canWatch(false, false));
    }

    // ================= Параметры сессии =================

    @Test
    @DisplayName("Без запроса берутся серверные значения")
    void paramsUseServerDefaultsWhenNothingRequested() {
        RemoteControlPolicy.EffectiveParams p =
                RemoteControlPolicy.resolveParams(null, null, null, 3, 854, 854, 600);
        assertEquals(3, p.fps());
        assertEquals(854, p.maxWidth());
        assertEquals(854, p.maxLongSide());
        assertEquals(600, p.ttlSeconds());
    }

    @Test
    @DisplayName("Клиент может попросить РЕЖЕ и МЕЛЬЧЕ (слабый канал)")
    void paramsAllowNarrowing() {
        RemoteControlPolicy.EffectiveParams p =
                RemoteControlPolicy.resolveParams(1, 480, 360, 3, 854, 854, 600);
        assertEquals(1, p.fps());
        assertEquals(480, p.maxWidth());
        assertEquals(360, p.maxLongSide());
    }

    @Test
    @DisplayName("Клиент НЕ может попросить чаще или крупнее предела")
    void paramsRejectWidening() {
        // Ключевая защита: 30 fps сломали бы устройство (rate-limit takeScreenshot),
        // а 4K-кадр — канал. Запрос молча сужается до серверных границ.
        RemoteControlPolicy.EffectiveParams p =
                RemoteControlPolicy.resolveParams(30, 4000, 4000, 3, 854, 854, 600);
        assertEquals(RemoteControlPolicy.MAX_FPS, p.fps());
        assertEquals(RemoteControlPolicy.MAX_FRAME_WIDTH, p.maxWidth());
        assertEquals(RemoteControlPolicy.MAX_FRAME_LONG_SIDE, p.maxLongSide());
    }

    @Test
    @DisplayName("Битые серверные настройки клампятся, а не ломают сессию")
    void paramsClampServerSettingsToo() {
        // Настройку можно испортить в БД; сессия из-за этого падать не должна.
        RemoteControlPolicy.EffectiveParams tooBig =
                RemoteControlPolicy.resolveParams(null, null, null, 999, 99999, 99999, 999999);
        assertEquals(RemoteControlPolicy.MAX_FPS, tooBig.fps());
        assertEquals(RemoteControlPolicy.MAX_FRAME_WIDTH, tooBig.maxWidth());
        assertEquals(RemoteControlPolicy.MAX_FRAME_LONG_SIDE, tooBig.maxLongSide());
        assertEquals(RemoteControlPolicy.MAX_TTL_SECONDS, tooBig.ttlSeconds());

        RemoteControlPolicy.EffectiveParams tooSmall =
                RemoteControlPolicy.resolveParams(null, null, null, 0, 0, 0, 0);
        assertEquals(RemoteControlPolicy.MIN_FPS, tooSmall.fps());
        assertEquals(RemoteControlPolicy.MIN_FRAME_WIDTH, tooSmall.maxWidth());
        assertEquals(RemoteControlPolicy.MIN_FRAME_LONG_SIDE, tooSmall.maxLongSide());
        assertEquals(RemoteControlPolicy.MIN_TTL_SECONDS, tooSmall.ttlSeconds());
    }

    @Test
    @DisplayName("Ограничивается ДЛИННАЯ сторона кадра (техдолг №38), а не только ширина")
    void longSideLimitJustifiedByMeasurement() {
        // Регрессия: при ограничении только ширины портретный экран 854×1850 давал кадр
        // ~101 КБ вместо ~26 КБ. Здесь зафиксирован смысл исправления и его причина.
        assertEquals(RemoteControlPolicy.MAX_FRAME_WIDTH, RemoteControlPolicy.MAX_FRAME_LONG_SIDE);
        assertNotNull(RemoteControlPolicy.LONG_SIDE_LIMIT_RATIONALE);
        assertTrue(RemoteControlPolicy.LONG_SIDE_LIMIT_RATIONALE.contains("длинная сторона"));
        assertTrue(RemoteControlPolicy.LONG_SIDE_LIMIT_RATIONALE.contains("101"));

        RemoteControlPolicy.EffectiveParams p =
                RemoteControlPolicy.resolveParams(null, null, null, 3, 854, 854, 600);
        assertEquals(854, p.maxLongSide(), "длинная сторона идёт в параметры сессии");
    }

    @Test
    @DisplayName("Верхняя граница fps обоснована замером платформенного rate-limit")
    void fpsCapIsJustifiedByMeasurement() {
        // Если кто-то поднимет предел «для плавности», он должен увидеть причину.
        assertEquals(3, RemoteControlPolicy.MAX_FPS);
        assertNotNull(RemoteControlPolicy.FPS_LIMIT_RATIONALE);
        assertTrue(RemoteControlPolicy.FPS_LIMIT_RATIONALE.contains("rate-limit"));
    }

    // ================= TTL =================

    @Test
    @DisplayName("Сессия в пределах TTL не закрывается")
    void sessionAliveBeforeExpiry() {
        assertNull(RemoteControlPolicy.expiryReason(1000, 2000));
    }

    @Test
    @DisplayName("TTL истёк — причина закрытия TTL (страховка от «вечной» сессии)")
    void sessionExpiresAtTtl() {
        assertEquals(RemoteSession.REASON_TTL, RemoteControlPolicy.expiryReason(2000, 2000));
        assertEquals(RemoteSession.REASON_TTL, RemoteControlPolicy.expiryReason(2001, 2000));
    }

    @Test
    @DisplayName("Карта параметров для логов не содержит секретов")
    void describeContainsOnlySizingParameters() {
        var map = RemoteControlPolicy.describe(
                new RemoteControlPolicy.EffectiveParams(3, 854, 854, 600));
        assertEquals(4, map.size());
        assertTrue(map.containsKey("fps"));
        assertTrue(map.containsKey("maxWidth"));
        assertTrue(map.containsKey("maxLongSide"));
        assertTrue(map.containsKey("ttlSeconds"));
    }
}
