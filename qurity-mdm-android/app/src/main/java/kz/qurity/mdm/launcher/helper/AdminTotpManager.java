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

package kz.qurity.mdm.launcher.helper;

import android.content.Context;

import androidx.annotation.Nullable;

import java.util.Arrays;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.TotpPolicy;

/**
 * Второй фактор (TOTP) входа в админ-панель клиента: обвязка над {@link AdminTotpStore}.
 *
 * <p>Пароль проверяет {@link AdminPasswordManager}, затем — при включённом втором факторе — код TOTP
 * проверяет этот класс. <b>Счётчик попыток общий с паролем</b> ({@link AdminPasswordManager#next}),
 * иначе TOTP стал бы неограниченным оракулом подбора. Коды и секреты никогда не логируются.
 */
public final class AdminTotpManager {

    /** Итог проверки второго фактора. */
    public enum Status {
        /** Код принят. */
        OK,
        /** Код неверный (счётчик попыток увеличен). */
        WRONG,
        /** Ввод заблокирован по числу неудачных попыток. */
        LOCKED,
        /** Проверить нельзя: нет материала секрета/сбой Keystore (fail-closed). */
        UNAVAILABLE,
        /** Второй фактор не включён. */
        DISABLED
    }

    private AdminTotpManager() {
        // утилитный класс
    }

    /** Включён ли второй фактор. */
    public static boolean isEnabled(Context context) {
        return AdminTotpStore.getInstance(context).isEnabled();
    }

    /** Алгоритм второго фактора. */
    public static TotpPolicy.Algorithm algorithm(Context context) {
        return AdminTotpStore.getInstance(context).algorithm();
    }

    /** Режим хранения секрета (для диагностики/UI). */
    public static AdminTotpStore.Mode mode(Context context) {
        return AdminTotpStore.getInstance(context).mode();
    }

    /** Заблокирован ли ввод (общий счётчик с паролем). */
    public static boolean isLocked(Context context, long now) {
        return AdminPasswordManager.isLocked(AdminPasswordManager.loadAttempts(context), now);
    }
    /**
     * Проверяет код TOTP как второй фактор: окно ±1 шаг, replay-guard, общий счётчик попыток.
     *
     * <p>При успехе счётчик неудач сбрасывается, принятый шаг запоминается.
     * При сбое чтения/крипто (нет HMAC) — код не принимается (fail-closed), статус
     * {@link Status#UNAVAILABLE} (UI покажет понятную причину, а не «неверный код»).
     *
     * @param nowMillis текущее время в <b>миллисекундах</b> ({@code System.currentTimeMillis()}):
     *                  счётчик попыток работает в миллисекундах, а арифметика TOTP — в секундах,
     *                  перевод выполняет {@link TotpPolicy#secondsOfMillis(long)}
     */
    public static Status verifyStepUp(final Context context, @Nullable String code, long nowMillis) {
        final AdminTotpStore store = AdminTotpStore.getInstance(context);
        if (!store.isEnabled()) {
            return Status.DISABLED;
        }
        if (isLocked(context, nowMillis)) {
            return Status.LOCKED;
        }
        TotpPolicy.Result result = TotpPolicy.verify(new TotpPolicy.CodeSource() {
            @Override
            public String codeAt(long step) {
                byte[] hash = store.hmac(counter(step));
                return hash == null ? null : TotpPolicy.codeAtHash(hash, TotpPolicy.DIGITS);
            }
        }, code, TotpPolicy.secondsOfMillis(nowMillis), TotpPolicy.STEP_SECONDS, TotpPolicy.DIGITS,
                TotpPolicy.WINDOW_STEPS, store.lastAcceptedStep());

        boolean ok = result.ok;
        AdminPasswordManager.saveAttempts(context, AdminPasswordManager.next(
                AdminPasswordManager.loadAttempts(context), ok, nowMillis));
        if (!ok) {
            return counterIsUsable(store) ? Status.WRONG : Status.UNAVAILABLE;
        }
        store.setLastAcceptedStep(result.step);
        return Status.OK;
    }

    /** Можно ли вообще посчитать HMAC (иначе «проверить нельзя» — честный текст вместо «неверный код»). */
    private static boolean counterIsUsable(AdminTotpStore store) {
        return store.hmac(counter(0L)) != null;
    }

    /**
     * Проверка кода против ещё НЕ сохранённого секрета (шаг включения второго фактора).
     *
     * @param nowMillis текущее время в <b>миллисекундах</b>
     */
    public static boolean verifyPending(String secretBase32, @Nullable TotpPolicy.Algorithm algorithm,
                                        @Nullable String code, long nowMillis) {
        byte[] secret = TotpPolicy.base32Decode(secretBase32);
        if (secret == null || secret.length == 0) {
            return false;
        }
        try {
            return TotpPolicy.verify(secret, code, TotpPolicy.secondsOfMillis(nowMillis),
                    TotpPolicy.STEP_SECONDS, TotpPolicy.DIGITS,
                    algorithm == null ? TotpPolicy.Algorithm.SHA256 : algorithm,
                    TotpPolicy.WINDOW_STEPS, -1L).ok;
        } finally {
            Arrays.fill(secret, (byte) 0);
        }
    }

    /**
     * Включает второй фактор (код уже должен быть проверен через {@link #verifyPending}).
     *
     * @param recoveryCode одноразовый код восстановления (показывается администратору один раз)
     */
    public static boolean enable(Context context, String secretBase32,
                                 @Nullable TotpPolicy.Algorithm algorithm, @Nullable String recoveryCode) {
        String hash = recoveryCode == null ? null : TotpPolicy.recoveryCodeHash(recoveryCode);
        return AdminTotpStore.getInstance(context).enable(secretBase32, algorithm, hash);
    }

    /** Отключает второй фактор по одноразовому коду восстановления. */
    public static boolean disableByRecoveryCode(Context context, @Nullable String code) {
        AdminTotpStore store = AdminTotpStore.getInstance(context);
        String hash = store.recoveryHash();
        if (hash == null || !TotpPolicy.matchesRecoveryCode(code, hash)) {
            return false;
        }
        store.disable();
        return true;
    }

    /** Отключает второй фактор (администратор уже прошёл проверку пароля и кода). */
    public static void disable(Context context) {
        AdminTotpStore.getInstance(context).disable();
    }

    /** Событие для удалённого лога — без кодов, секретов и хешей. */
    public static void logEvent(Context context, String event) {
        RemoteLogger.log(context, Const.LOG_INFO, "Admin TOTP: " + event);
    }

    /** 8-байтовый big-endian счётчик шага (совпадает с расчётом в {@link TotpPolicy}). */
    private static byte[] counter(long step) {
        byte[] bytes = new byte[8];
        long value = step;
        for (int i = 7; i >= 0; i--) {
            bytes[i] = (byte) (value & 0xFF);
            value >>= 8;
        }
        return bytes;
    }
}
