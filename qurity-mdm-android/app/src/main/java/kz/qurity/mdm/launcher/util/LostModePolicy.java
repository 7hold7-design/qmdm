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

package kz.qurity.mdm.launcher.util;

import kz.qurity.mdm.launcher.json.ServerConfig;

/**
 * Чистая логика режима «Потеряно» (анти-кража, V66).
 *
 * <p><b>Почему отдельный класс.</b> Правила «показывать ли экран потери», «какие контакты выводить»,
 * «разрешён ли тайный админ-жест» и «насколько агрессивно опрашивать геолокацию» проверяются
 * JVM-тестами ({@code LostModePolicyTest}), как {@code FileAccessPolicy}: на устройстве это видно
 * только глазами, а ошибка здесь означает либо незакрытый экран на украденном устройстве, либо
 * утечку входа в админ-панель.
 *
 * <p>Текст и контакты — недоверенный ввод (пришли с сервера). В логи не пишутся
 * ({@code 04-security-mdm.md} §1.2): см. {@link #describeForLog}.
 *
 * <p>Разбор решений — {@code memory-bank/adr-035-lost-mode.md}.
 */
public final class LostModePolicy {

    /** Причина блокировки «потеряно» (совпадает с {@code LockActivity.LOCK_REASON_LOST}). */
    public static final String LOCK_REASON_LOST = "lost";

    /** Интервал слежения в режиме потери (секунды) — чаще обычного. */
    public static final int LOST_LOCATION_INTERVAL_SEC = 10;

    /** Ограничение длины сообщения на экране потери (совпадает с серверным 500). */
    public static final int MAX_MESSAGE_LENGTH = 500;

    /** Длительность сирены по умолчанию (секунды), если payload её не задал. */
    public static final int DEFAULT_SIREN_DURATION_SEC = 60;

    private LostModePolicy() {
    }

    /** Активен ли режим «Потеряно» по текущей конфигурации. */
    public static boolean isActive(ServerConfig config) {
        if (config == null || config.getLostMode() == null) {
            return false;
        }
        return Boolean.TRUE.equals(config.getLostMode().getEnabled());
    }

    /**
     * Причина блокировки Lost Mode или {@code null}, если режим выключен — единая точка решения
     * для {@code MainActivity}/{@code ConfigUpdater}.
     */
    public static String lockReason(ServerConfig config) {
        return isActive(config) ? LOCK_REASON_LOST : null;
    }

    /**
     * Разрешён ли тайный жест входа в админ-панель при данной причине блокировки.
     * При {@code LOCK_REASON_LOST} — <b>запрещён</b>: найденное чужое устройство не должно открывать
     * админ-панель клиента (снятие режима — только с сервера).
     */
    public static boolean isAdminGestureAllowed(String lockReason) {
        return !LOCK_REASON_LOST.equals(lockReason);
    }

    /**
     * Сообщение для экрана потери: текст администратора, обрезанный до {@link #MAX_MESSAGE_LENGTH},
     * либо {@code null}, если сообщение не задано (тогда экран покажет строку по умолчанию).
     */
    public static String sanitizeMessage(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() <= MAX_MESSAGE_LENGTH ? trimmed : trimmed.substring(0, MAX_MESSAGE_LENGTH);
    }

    /** Есть ли телефон для возврата. */
    public static boolean hasPhone(ServerConfig config) {
        return config != null && config.getLostMode() != null
                && notBlank(config.getLostMode().getContactPhone());
    }

    /** Есть ли e-mail для возврата. */
    public static boolean hasEmail(ServerConfig config) {
        return config != null && config.getLostMode() != null
                && notBlank(config.getLostMode().getContactEmail());
    }

    /** Телефон для возврата либо {@code null}. */
    public static String contactPhone(ServerConfig config) {
        return hasPhone(config) ? config.getLostMode().getContactPhone().trim() : null;
    }

    /** E-mail для возврата либо {@code null}. */
    public static String contactEmail(ServerConfig config) {
        return hasEmail(config) ? config.getLostMode().getContactEmail().trim() : null;
    }

    /**
     * Интервал опроса геолокации в режиме потери (секунды). Всегда не больше
     * {@link #LOST_LOCATION_INTERVAL_SEC}: следить нужно чаще, чем в обычном режиме.
     */
    public static int locationIntervalSec(Integer configuredInterval) {
        if (configuredInterval == null || configuredInterval <= 0) {
            return LOST_LOCATION_INTERVAL_SEC;
        }
        return Math.min(configuredInterval, LOST_LOCATION_INTERVAL_SEC);
    }

    /**
     * Отключать ли заморозку позиции при покое в режиме потери. Всегда {@code false}: устройство
     * может лежать без движения, но координаты нужны (иначе «покой» спрятал бы последнюю точку).
     */
    public static boolean freezeWhenStill() {
        return false;
    }

    /** Длительность сирены из payload (в секундах), с клампингом в [5, 600] и дефолтом. */
    public static int sirenDurationSec(Integer fromPayload) {
        if (fromPayload == null || fromPayload < 5) {
            return DEFAULT_SIREN_DURATION_SEC;
        }
        return Math.min(fromPayload, 600);
    }

    /**
     * Описание режима <b>для лога</b>: без текста сообщения и без значений контактов
     * ({@code 04-security-mdm.md} §1.2).
     */
    public static String describeForLog(ServerConfig config) {
        if (!isActive(config)) {
            return "lostMode=inactive";
        }
        int length = config.getLostMode().getMessage() == null ? 0 : config.getLostMode().getMessage().length();
        return "lostMode=active hasPhone=" + hasPhone(config) + " hasEmail=" + hasEmail(config)
                + " messageLength=" + length;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }
}
