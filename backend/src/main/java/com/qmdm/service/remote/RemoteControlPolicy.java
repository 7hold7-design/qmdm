package com.qmdm.service.remote;

import java.util.Map;

/**
 * Политика сессии удалённого управления (G10): чистые функции, без Spring и БД.
 *
 * <p><b>Почему это отдельный класс, а не код внутри сервиса.</b> Здесь лежат решения,
 * которые нельзя проверить «на глаз», а тестировать через Spring-контекст — дорого и
 * косвенно. Тот же приём уже принят в проекте: {@code FileAccessPolicy} и
 * {@code PluginApiAccessPolicy} на клиенте, {@code GeofenceEvaluator} и
 * {@code ComplianceEvaluator} на сервере.
 *
 * <p>Все значения приходят из окружения/настроек ({@code app_settings}), поэтому функции
 * не «зашивают» пределы внутри себя — иначе изменение настройки не влияло бы на проверку.
 */
public final class RemoteControlPolicy {

    /** Минимальная поддерживаемая версия Android: {@code AccessibilityService.takeScreenshot}. */
    public static final int MIN_API_LEVEL = 30;

    /** Верхняя граница частоты кадров. Определена <b>замером</b>, а не предпочтением. */
    public static final int MAX_FPS = 3;

    /** Нижняя граница: 1 кадр/с — сессия должна обновляться, иначе она бесполезна. */
    public static final int MIN_FPS = 1;

    /**
     * Верхняя граница <b>ширины</b> кадра. <b>Legacy</b>-параметр: сохранён, потому что уже
     * выпущенные клиенты читают поле {@code maxWidth} и менять его смысл «молча» нельзя
     * ({@code 03-api-contracts.md} §1.2). Новые клиенты используют
     * {@link #MAX_FRAME_LONG_SIDE}.
     */
    public static final int MAX_FRAME_WIDTH = 854;

    /** Нижняя граница ширины кадра (legacy, для {@code maxWidth}). */
    public static final int MIN_FRAME_WIDTH = 320;

    /** Верхняя граница <b>длинной стороны</b> кадра (854 ≈ 480p по длинной стороне). */
    public static final int MAX_FRAME_LONG_SIDE = 854;

    /** Нижняя граница длинной стороны: мельче — на экране не разобрать элементы управления. */
    public static final int MIN_FRAME_LONG_SIDE = 320;

    /**
     * Почему ограничивается <b>длинная</b> сторона, а не ширина — это исправление, а не «уточнение».
     *
     * <p>Боевой прогон (2026-11-20, {@code adr-004} §«G10.4») показал: при ограничении
     * <b>ширины</b> портретный экран 854×1850 даёт кадр <b>~101 КБ</b> вместо ~26 КБ
     * ландшафтного 480p — то есть в ~3.9 раза больше пикселей, и фактическая частота падает
     * до ~2 fps. Ограничение по ширине <b>не является</b> ограничением по площади кадра.
     */
    public static final String LONG_SIDE_LIMIT_RATIONALE =
            "Ограничивается длинная сторона: при ограничении только ширины портретный экран "
                    + "854×1850 даёт кадр ~101 КБ вместо ~26 КБ (замер боевого прогона)";



    /** Верхняя граница TTL. Сессия — не «открытый канал навсегда». */
    public static final int MAX_TTL_SECONDS = 3600;

    /** Нижняя граница TTL: меньше — администратор не успеет ничего увидеть. */
    public static final int MIN_TTL_SECONDS = 30;

    /**
     * Почему верхняя граница fps именно такая — важная деталь, а не произвол.
     *
     * <p>Замер на RF8N90KMN9J (API 31, см. {@code adr-004} §«Спайк G10.0») показал:
     * {@code AccessibilityService.takeScreenshot()} <b>отклоняет слишком частые вызовы</b>
     * ({@code errorCode=3}). Подряд идущие снимки: <b>1 успешный из 10</b>; при паузе 250 мс —
     * 10 из 10; при 300 мс — стабильно 10 из 10. Значит без пейсинга клиент получил бы ~10 %
     * кадров и «дёрганое» изображение, при этом ошибка выглядела бы как случайная.
     */
    public static final String FPS_LIMIT_RATIONALE =
            "Ограничение fps задано платформенным rate-limit takeScreenshot: "
                    + "без паузы проходит 1 кадр из 10, при 300 мс — 10 из 10";

    private RemoteControlPolicy() {
        // утилитный класс
    }

    /**
     * Допустима ли сессия на этом устройстве.
     *
     * <p>Отказ <b>до</b> отправки команды: иначе устройство получило бы запрос, не смогло
     * его выполнить и отчиталось сбоем — администратор увидел бы «ошибка устройства» вместо
     * «эта версия Android не поддерживает». Та же логика, что у снимка экрана в B3.
     *
     * @param apiLevel              версия Android ({@code null}, если устройство ещё не сообщало)
     * @param screenshotsForbidden  запрещены ли снимки экрана конфигурацией устройства
     * @return причина отказа либо {@code null}, если сессия допустима
     */
    public static String checkSessionAllowed(Integer apiLevel, boolean screenshotsForbidden) {
        if (apiLevel == null || apiLevel < MIN_API_LEVEL) {
            return "Удалённое управление поддерживается только на Android 11 (API 30) и выше";
        }
        if (screenshotsForbidden) {
            // Политика «запретить снимки экрана» не должна обходиться из панели: иначе
            // владелец устройства не может доверять настройке (04-security-mdm.md §3.1).
            return "Для устройства запрещены снимки экрана (конфигурация не позволяет)";
        }
        return null;
    }

    /**
     * Приводит запрошенные параметры сессии к серверным границам.
     *
     * <p>Значения из тела запроса <b>сужают</b>, но не расширяют пределы: клиент может
     * попросить реже и мельче (слабый канал), но не чаще и крупнее — это защита и
     * устройства (rate-limit), и канала (трафик, {@code 04-security-mdm.md} §2.5).
     */
    public static EffectiveParams resolveParams(Integer requestedFps,
                                                Integer requestedMaxWidth,
                                                Integer requestedMaxLongSide,
                                                int configuredFps,
                                                int configuredMaxWidth,
                                                int configuredMaxLongSide,
                                                int configuredTtlSeconds) {
        int fpsCap = clamp(configuredFps, MIN_FPS, MAX_FPS);
        int widthCap = clamp(configuredMaxWidth, MIN_FRAME_WIDTH, MAX_FRAME_WIDTH);
        int longSideCap = clamp(configuredMaxLongSide, MIN_FRAME_LONG_SIDE, MAX_FRAME_LONG_SIDE);
        int ttl = clamp(configuredTtlSeconds, MIN_TTL_SECONDS, MAX_TTL_SECONDS);

        int fps = requestedFps == null ? fpsCap : clamp(requestedFps, MIN_FPS, fpsCap);
        int width = requestedMaxWidth == null ? widthCap
                : clamp(requestedMaxWidth, MIN_FRAME_WIDTH, widthCap);
        // Длинная сторона — своё «желание» клиента со своими границами площади.
        int longSide = requestedMaxLongSide == null ? longSideCap
                : clamp(requestedMaxLongSide, MIN_FRAME_LONG_SIDE, longSideCap);

        return new EffectiveParams(fps, width, longSide, ttl);
    }

    /**
     * Можно ли разрешить управление (инъекцию) этому пользователю.
     *
     * <p><b>Инъекция приравнена к опасной операции</b> ({@code 04-security-mdm.md} §3.1):
     * она позволяет нажать любую кнопку в UI устройства, включая необратимые действия
     * (например, «Стереть данные» в настройках). Это, по сути, {@code WIPE_DEVICE} с
     * задержкой, поэтому право даётся только администратору. Оператор может <b>смотреть</b>,
     * но не управлять; роль «только чтение» не подключается вовсе.
     */
    public static boolean canInject(boolean hasAdminRole) {
        return hasAdminRole;
    }

    /**
     * Допустимо ли подключение роли к потоку сессии.
     *
     * <p>Просмотр экрана рабочего места — доступ к содержимому чужого экрана, поэтому роль
     * «только чтение» (VIEWER) не подключается: у неё нет причины видеть живое изображение.
     * Решение согласовано с аудиторией события {@code artifact.created} (B3), где
     * ADMIN/OPERATOR — единственные получатели.
     */
    public static boolean canWatch(boolean hasAdminRole, boolean hasOperatorRole) {
        return hasAdminRole || hasOperatorRole;
    }

    /**
     * Причина закрытия, которой следует закрыть сессию по времени.
     *
     * <p>Нужна, когда закрытие инициирует <b>сервер</b> (TTL/watchdog), а не устройство:
     * без явной причины в журнале осталось бы непонятное состояние.
     *
     * @param nowSeconds       текущее время (epoch seconds)
     * @param expiresAtSeconds момент истечения TTL
     * @return {@link com.qmdm.model.RemoteSession#REASON_TTL} либо {@code null}, если сессия жива
     */
    public static String expiryReason(long nowSeconds, long expiresAtSeconds) {
        return nowSeconds >= expiresAtSeconds
                ? com.qmdm.model.RemoteSession.REASON_TTL : null;
    }

    /**
     * Эффективные параметры сессии после применения серверных границ.
     *
     * <p>{@code maxWidth} — legacy-поле (ширина): сохраняется для уже выпущенных клиентов.
     * {@code maxLongSide} — ограничение по <b>длинной стороне</b>, которое используют новые
     * клиенты (исправление техдолга №38: портретный кадр ограничивался по ширине и вырастал
     * до ~101 КБ).
     */
    public record EffectiveParams(int fps, int maxWidth, int maxLongSide, int ttlSeconds) {
    }

    /** Диагностическая карта параметров (для логов/аудита; секретов не содержит). */
    public static Map<String, Object> describe(EffectiveParams params) {
        return Map.of(
                "fps", params.fps(),
                "maxWidth", params.maxWidth(),
                "maxLongSide", params.maxLongSide(),
                "ttlSeconds", params.ttlSeconds()
        );
    }

    private static int clamp(int value, int min, int max) {
        return Math.min(Math.max(value, min), max);
    }
}
