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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Чистая политика ограничений экрана блокировки (V60): CSV имён → битовая маска
 * {@code DevicePolicyManager.KEYGUARD_DISABLE_*}.
 *
 * <p><b>Зеркало серверного каталога</b> {@code com.qmdm.service.security.KeyguardFeatureCatalog}:
 * имена и маски совпадают слово в слово — расхождение означало бы, что панель предлагает функцию,
 * которую клиент не выключит (или выключит не ту). Источник значений —
 * {@code javap -constants} по {@code android.jar} + {@code api-versions.xml} (см. комментарий в
 * серверном каталоге).
 *
 * <p><b>Зачем фильтр по {@code minApi}</b>: на устройстве более старого API бит функции не действует,
 * и без фильтра мы бы писали {@code WARN} «не применилось» на каждом синхронизации — шум вместо
 * сигнала. Фича просто не отправляется платформе (панель показывает уровень «Android N+»).
 *
 * <p>Класс без Android-зависимостей — покрыт обычным JVM-тестом (паттерн {@code ScreenOnPolicy},
 * {@code AppSuspendPolicy}).
 */
public final class KeyguardFeaturePolicy {

    /**
     * Запись каталога: имя в CSV, битовая маска, минимальный API.
     *
     * <p>Обычный вложенный класс, а не {@code record}: клиент собирается с
     * {@code sourceCompatibility = VERSION_1_8} (records появились в Java 16) — см.
     * {@code .clinerules/01-android-client.md} §2.1.
     */
    public static final class Feature {

        private final String name;
        private final int mask;
        private final int minApi;

        Feature(String name, int mask, int minApi) {
            this.name = name;
            this.mask = mask;
            this.minApi = minApi;
        }

        public String name() {
            return name;
        }

        public int mask() {
            return mask;
        }

        public int minApi() {
            return minApi;
        }
    }

    private static final List<Feature> FEATURES = List.of(
            new Feature("widgets_all", 1, 17),
            new Feature("secure_camera", 2, 17),
            new Feature("secure_notifications", 4, 21),
            new Feature("unredacted_notifications", 8, 21),
            new Feature("trust_agents", 16, 21),
            new Feature("fingerprint", 32, 21),
            new Feature("face", 128, 28),
            new Feature("iris", 256, 28),
            new Feature("biometrics", 416, 28),
            new Feature("shortcuts_all", 512, 34)
    );

    private KeyguardFeaturePolicy() {
        // утилитный класс
    }

    /** Все записи каталога (для тестов и диагностики). */
    public static List<Feature> features() {
        return FEATURES;
    }

    /**
     * Битовая маска для CSV и уровня API. Неизвестные имена игнорируются, записи с
     * {@code minApi > apiLevel} не учитываются; пустое/{@code null} → {@code 0}
     * («снять все ограничения», то есть политика обратима).
     */
    public static int maskFor(String csv, int apiLevel) {
        Set<String> names = parse(csv);
        int mask = 0;
        for (Feature feature : FEATURES) {
            if (feature.minApi() <= apiLevel && names.contains(feature.name())) {
                mask |= feature.mask();
            }
        }
        return mask;
    }

    /** Читаемое описание маски для лога (имена, а не числа); пустая маска → «none». */
    public static String describe(int mask) {
        List<String> names = new ArrayList<>();
        for (Feature feature : FEATURES) {
            if (feature.mask() != 0 && (mask & feature.mask()) == feature.mask()) {
                names.add(feature.name());
            }
        }
        return names.isEmpty() ? "none" : String.join(",", names);
    }

    private static Set<String> parse(String csv) {
        Set<String> names = new LinkedHashSet<>();
        if (csv == null || csv.trim().isEmpty()) {
            return names;
        }
        for (String part : Arrays.asList(csv.split(","))) {
            String value = part.trim();
            if (!value.isEmpty()) {
                names.add(value);
            }
        }
        return names;
    }
}
