/*
 * Qurity MDM: Open Source Android MDM Software
 * https://qurity.kz
 *
 * Copyright (C) 2026 Qurity MDM
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package kz.qurity.mdm.launcher.remote;

/**
 * Политика клиента удалённого управления (G10): чистые функции, без Android API.
 *
 * <p><b>Почему отдельный класс.</b> Эти решения определяют, что произойдёт на устройстве,
 * и проверить их «на глаз» нельзя, а прогон на устройстве — дорогой. Тот же приём уже принят
 * в проекте: {@code FileAccessPolicy} и {@code PluginApiAccessPolicy}. Благодаря отсутствию
 * зависимостей от Android функции тестируются на JVM.
 *
 * <p><b>Главное решение здесь — пейсинг.</b> Замер на RF8N90KMN9J (API 31) показал:
 * {@code AccessibilityService.takeScreenshot()} <b>отклоняет слишком частые вызовы</b>
 * ({@code errorCode=3}). Подряд идущие снимки: <b>1 успешный из 10</b>; при паузе 250 мс —
 * 10 из 10; при 300 мс — стабильно 10 из 10. Поэтому «снимай как можно чаще» — не оптимизация,
 * а дефект: изображение становится дёрганым, а ошибка выглядит случайной.
 */
public final class RemoteControlPolicy {

    /** Минимальная версия Android: {@code AccessibilityService.takeScreenshot} (API 30). */
    public static final int MIN_API_LEVEL = 30;

    /** Верхняя граница fps (страховка, если сервер пришлёт больше). */
    public static final int MAX_FPS = 3;

    /** Нижняя граница fps. */
    public static final int MIN_FPS = 1;

    /** Верхняя граница ширины кадра. Legacy: сохранена для совместимости с полем maxWidth. */
    public static final int MAX_FRAME_WIDTH = 854;

    /** Нижняя граница ширины кадра (legacy). */
    public static final int MIN_FRAME_WIDTH = 320;

    /** Верхняя граница <b>длинной стороны</b> кадра (техдолг №38). */
    public static final int MAX_FRAME_LONG_SIDE = 854;

    /** Нижняя граница длинной стороны кадра. */
    public static final int MIN_FRAME_LONG_SIDE = 320;

    /**
     * Минимальная пауза между кадрами (мс) — <b>измеренная</b>, а не выбранная.
     *
     * <p>Значение задано с запасом относительно порога 250 мс: на замере 250 мс давали
     * 10/10 в одном прогоне и 9/10 в другом, то есть 250 мс — граница, а 300 мс — устойчивое
     * значение. Для рабочей частоты 3 fps пауза и так ≈333 мс, поэтому пейсинг берём по fps.
     */
    public static final long MIN_FRAME_INTERVAL_MS = 300;

    /** Качество JPEG для кадра (компромисс «читаемость / трафик» по замеру). */
    public static final int JPEG_QUALITY = 60;

    private RemoteControlPolicy() {
        // утилитный класс
    }

    /**
     * Пауза между кадрами для заданной частоты.
     *
     * <p>Берётся максимум из «паузы по частоте» и измеренного минимума: если сервер пришлёт
     * 10 fps, клиент всё равно не станет снимать чаще измеренного предела — иначе получит
     * поток отказов вместо картинки.
     */
    public static long frameIntervalMs(int fps) {
        int safeFps = clamp(fps, MIN_FPS, MAX_FPS);
        long byFps = 1000L / safeFps;
        return Math.max(byFps, MIN_FRAME_INTERVAL_MS);
    }

    /**
     * Приводит параметры сессии, полученные от сервера, к допустимым на устройстве.
     *
     * <p><b>Длинная сторона (техдолг №38).</b> Клиент уменьшает кадр по <b>длинной</b> стороне:
     * при ограничении только ширины портретный экран давал кадр в разы тяжелее ландшафтного
     * (замер: ~101 КБ против ~26 КБ). {@code serverMaxLongSide}, если сервер его не прислал (0),
     * заменяется на {@code serverMaxWidth} — совместимость со старым сервером.
     */
    public static SessionParams sanitize(int serverFps, int serverMaxWidth, int serverMaxLongSide) {
        int width = clamp(serverMaxWidth, MIN_FRAME_WIDTH, MAX_FRAME_WIDTH);
        int longSideSource = serverMaxLongSide > 0 ? serverMaxLongSide : serverMaxWidth;
        int longSide = clamp(longSideSource, MIN_FRAME_LONG_SIDE, MAX_FRAME_LONG_SIDE);
        return new SessionParams(
                clamp(serverFps, MIN_FPS, MAX_FPS),
                width,
                longSide);
    }

    /**
     * Поддерживает ли устройство удалённое управление.
     *
     * <p>Проверяется <b>до</b> любых действий: на API ниже 30 нет тихого снимка экрана,
     * и сессия заведомо не состоится.
     */
    public static boolean isSupported(int apiLevel) {
        return apiLevel >= MIN_API_LEVEL;
    }

    /**
     * Следует ли выполнить команду ввода (жест/текст).
     *
     * <p><b>Двойная защита.</b> Условий два, и оба обязательны:
     * <ul>
     *   <li>{@code injectionAllowed} — право пришло от сервера (роль ADMIN);</li>
     *   <li>{@code sessionActive} — сессия действительно идёт.</li>
     * </ul>
     * Клиент не «доверяет» тому, что раз право выдано, можно выполнять всё: закрытая
     * сессия не должна принимать ввод, даже если сообщения ещё летят по сети.
     */
    public static boolean shouldPerformInput(boolean injectionAllowed, boolean sessionActive) {
        return injectionAllowed && sessionActive;
    }

    /**
     * Допустимы ли нормализованные координаты.
     *
     * <p>Координаты приходят нормированными ({@code 0..1}), потому что экраны разные
     * (1080×2400 против планшета). Значение вне диапазона — признак подделки или ошибки:
     * выполнять такой жест нельзя, он попал бы «мимо» либо в неожиданное место.
     */
    public static boolean areCoordinatesValid(float normalizedX, float normalizedY) {
        return isUnit(normalizedX) && isUnit(normalizedY);
    }

    /** Переводит нормированную координату в пиксели текущего экрана. */
    public static float toPixels(float normalized, int screenSize) {
        if (!isUnit(normalized) || screenSize <= 0) {
            return -1f;
        }
        return normalized * screenSize;
    }

    /**
     * Истекла ли сессия по сроку.
     *
     * <p>Клиент закрывает сессию сам, не дожидаясь сервера: «вечная» сессия на устройстве
     * означала бы, что индикатор висит, а экран продолжает сниматься.
     */
    public static boolean isExpired(long nowMs, long expiresAtMs) {
        return nowMs >= expiresAtMs;
    }

    /** Допустимые параметры сессии на устройстве. */
    public static final class SessionParams {
        private final int fps;
        private final int maxWidth;
        private final int maxLongSide;

        SessionParams(int fps, int maxWidth, int maxLongSide) {
            this.fps = fps;
            this.maxWidth = maxWidth;
            this.maxLongSide = maxLongSide;
        }

        public int getFps() {
            return fps;
        }

        public int getMaxWidth() {
            return maxWidth;
        }

        /**
         * Максимальная длинная сторона кадра (техдолг №38) — по ней уменьшается снимок.
         *
         * <p>Именно это значение передаётся источнику кадров: ограничение по ширине не
         * ограничивало площадь, и портретный экран «раздувал» кадр.
         */
        public int getMaxLongSide() {
            return maxLongSide;
        }

        /** Пауза между кадрами для этих параметров. */
        public long frameIntervalMs() {
            return RemoteControlPolicy.frameIntervalMs(fps);
        }
    }

    private static boolean isUnit(float value) {
        return value >= 0f && value <= 1f && !Float.isNaN(value);
    }

    private static int clamp(int value, int min, int max) {
        return Math.min(Math.max(value, min), max);
    }
}
