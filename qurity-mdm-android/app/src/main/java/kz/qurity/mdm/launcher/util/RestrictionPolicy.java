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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Планирование применения ограничений устройства (Android {@code UserManager.DISALLOW_*}).
 *
 * <p><b>Зачем отдельный класс.</b> Ограничения приходят из конфигурации одной CSV-строкой
 * ({@code configurations.restrictions}) и применяются через
 * {@code DevicePolicyManager.addUserRestriction} / {@code clearUserRestriction}. Прежняя
 * реализация снимала <b>весь</b> набор при каждом обновлении конфигурации и вешала его заново
 * уже после установки приложений — между снятием и повторным применением защита была
 * <b>отключена</b> (минуты). Здесь считается разница «что применено → что требуется», поэтому
 * неизменившиеся ограничения не трогаются вовсе.
 *
 * <p>Класс <b>чистый</b> (никаких Android-типов) и покрыт JVM-тестами
 * ({@code RestrictionPolicyTest}).
 */
public final class RestrictionPolicy {

    private RestrictionPolicy() {
    }

    /**
     * Разбор CSV: обрезка пробелов, отсев пустых элементов, дедупликация
     * (порядок первого появления сохраняется).
     */
    public static List<String> parse(String csv) {
        List<String> result = new ArrayList<>();
        if (csv == null || csv.trim().isEmpty()) {
            return result;
        }
        Set<String> seen = new LinkedHashSet<>();
        for (String token : csv.split(",")) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty()) {
                seen.add(trimmed);
            }
        }
        return new ArrayList<>(seen);
    }

    /** CSV из списка значений; пустой список — пустая строка. */
    public static String toCsv(List<String> values) {
        if (values == null || values.isEmpty()) {
            return "";
        }
        return String.join(",", values);
    }

    /** Список без значений из указанного CSV. */
    public static List<String> without(List<String> base, String csvToRemove) {
        List<String> result = new ArrayList<>();
        if (base == null) {
            return result;
        }
        Set<String> remove = new LinkedHashSet<>(parse(csvToRemove));
        for (String r : base) {
            if (!remove.contains(r)) {
                result.add(r);
            }
        }
        return result;
    }

    /** Что сделать на устройстве, чтобы перейти от применённого набора к требуемому. */
    public static final class Plan {
        /** Ограничения, которых нет среди применённых, — включить. */
        public final List<String> toAdd;
        /** Ограничения, которые были применены, но их нет в конфигурации, — снять. */
        public final List<String> toRemove;

        public Plan(List<String> toAdd, List<String> toRemove) {
            this.toAdd = toAdd;
            this.toRemove = toRemove;
        }

        public boolean isEmpty() {
            return toAdd.isEmpty() && toRemove.isEmpty();
        }
    }

    /**
     * Разница «применённые → требуемые».
     *
     * <p>Неизменившиеся ограничения не попадают ни в {@code toAdd}, ни в {@code toRemove} —
     * их состояние на устройстве не трогается.
     */
    public static Plan plan(String appliedCsv, String desiredCsv) {
        List<String> applied = parse(appliedCsv);
        List<String> desired = parse(desiredCsv);
        Set<String> appliedSet = new LinkedHashSet<>(applied);
        Set<String> desiredSet = new LinkedHashSet<>(desired);

        List<String> toAdd = new ArrayList<>();
        for (String r : desired) {
            if (!appliedSet.contains(r)) {
                toAdd.add(r);
            }
        }
        List<String> toRemove = new ArrayList<>();
        for (String r : applied) {
            if (!desiredSet.contains(r)) {
                toRemove.add(r);
            }
        }
        return new Plan(toAdd, toRemove);
    }

    /**
     * Ключи из запрошенного набора, фактическое состояние которых на устройстве не совпало
     * с ожидаемым.
     *
     * <p><b>Зачем.</b> Платформа <b>молча игнорирует</b> неизвестный ключ:
     * {@code addUserRestriction("no_config_private_dns")} не бросает исключение и ничего не
     * сохраняет (доказано на стенде 2026-12-19, {@code memory-bank/plan-samsung-debloat.md} §10).
     * Поэтому «запрос ушёл без ошибки» ещё не значит «ограничение действует»: сверяем с фактическим
     * набором ({@code DevicePolicyManager.getUserRestrictions(admin)}), и расхождение попадает
     * в лог устройства — панельная галочка перестаёт быть «обещанием».
     *
     * @param requested ключи, к которым применялась операция
     * @param mustBeSet {@code true} — ожидаем, что ключ установлен (добавление);
     *                  {@code false} — что снят (снятие)
     * @param actual    фактический набор установленных ограничений; {@code null} — прочитать
     *                  не удалось («не смог прочитать» ≠ «не применилось», ничего не сообщаем)
     * @return ключи, состояние которых не совпало (в порядке запроса, без дублей и пустых)
     */
    public static List<String> mismatched(List<String> requested, boolean mustBeSet, Set<String> actual) {
        List<String> result = new ArrayList<>();
        if (requested == null || actual == null) {
            return result;
        }
        Set<String> seen = new LinkedHashSet<>();
        for (String r : requested) {
            if (r == null || r.trim().isEmpty() || !seen.add(r)) {
                continue;
            }
            if (actual.contains(r) != mustBeSet) {
                result.add(r);
            }
        }
        return result;
    }
}
