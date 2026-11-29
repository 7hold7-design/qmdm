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

/**
 * Правило выбора фикса геолокации для отправки на сервер (учёт разброса GPS).
 *
 * <p><b>Проблема, которую решает правило.</b> Клиент слушает два провайдера —
 * {@code GPS} и {@code NETWORK} ({@code service/LocationService}). Сетевой фикс приходит
 * почти мгновенно, но его точность — десятки и сотни метров, а GPS даёт 5–15 м и ещё
 * скорость с курсом. Отправлялся же <b>первый</b> фикс интервала, поэтому на карту уходили
 * грубые сетевые точки: измерено на боевом контуре (поездка на автомобиле, 2026-11-28):
 * средняя точность сохранённых точек — <b>110 м</b> (из 167 точек лишь 16 имели ≤ 50 м),
 * скорость/курс пусты, трек «размазан» на 50–150 м.
 *
 * <p><b>Решение.</b> Внутри интервала держим <b>самый точный</b> фикс и отправляем его
 * (а не первый пришедший). Логика чистая, без Android-API, поэтому покрыта JVM-тестами:
 * {@code LocationFixPolicyTest}.
 */
public final class LocationFixPolicy {

    /** Точность «неизвестна» — такой фикс выбирается последним (Android может отдать 0 или NaN). */
    public static final float UNKNOWN_ACCURACY = Float.MAX_VALUE;

    private LocationFixPolicy() {
    }

    /**
     * Лучше ли новый фикс уже выбранного кандидата?
     *
     * <p>Сравнивается только точность: время внутри интервала уже отфильтровано вызывающим
     * кодом, а «свежесть» не различает фиксы — GPS-фикс может прийти раньше сетевого и быть
     * заметно точнее. При равной точности кандидат <b>не</b> заменяется: иначе выбор дрожал бы
     * между двумя равнозначными фиксами.
     */
    public static boolean isBetter(float candidateAccuracy, float currentAccuracy) {
        return normalized(candidateAccuracy) < normalized(currentAccuracy);
    }

    /**
     * Точность как сопоставимое число.
     *
     * <p>{@code NaN}, {@code 0} и отрицательные значения означают «провайдер не сообщил
     * точность» — такие фиксы не должны вытеснять измеренные (иначе грубый фикс без метрики
     * затирал бы хороший GPS-фикс).
     */
    static float normalized(float accuracy) {
        if (Float.isNaN(accuracy) || accuracy <= 0f) {
            return UNKNOWN_ACCURACY;
        }
        return accuracy;
    }
}
