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
 * Приёмник команд ввода (G10): тап, свайп, клавиша, текст.
 *
 * <p><b>Почему интерфейс.</b> Непосредственная инъекция — это {@code dispatchGesture} и
 * {@code ACTION_SET_TEXT}, которые нельзя выполнить в тесте JVM. С интерфейсом логика
 * сессии («инъекция запрещена оператору», «координаты вне диапазона отброшены»)
 * проверяется фейком, а не «на глаз» на устройстве.
 *
 * <p><b>Гарантии безопасности.</b> Реализация обязана:
 * <ul>
 *   <li>не выполнять ввод, если он не разрешён (проверка — {@link RemoteControlPolicy});</li>
 *   <li>не логировать <b>содержимое</b> вводимого текста никогда
 *       ({@code 04-security-mdm.md} §1.2);</li>
 *   <li>завершать жест только по callback ({@code GestureResultCallback}): код возврата
 *       {@code dispatchGesture} не доказывает, что жест выполнен (проверено спайком).</li>
 * </ul>
 */
public interface InputSink {

    /**
     * Логические системные клавиши.
     *
     * <p>Определены <b>здесь</b>, а не берутся из {@code AccessibilityService}: чистая логика
     * сессии не должна зависеть от Android-констант, иначе её нельзя проверить тестом на JVM.
     * Соответствие реальным значениям задаёт реализация.
     */
    int ACTION_BACK = 1;
    int ACTION_HOME = 2;
    int ACTION_RECENTS = 3;
    int ACTION_NOTIFICATIONS = 4;

    /** Можно ли вообще выполнять ввод (например, есть ли accessibility-сервис). */
    boolean isReady();

    /**
     * Тап в точке.
     *
     * @param x пиксель по горизонтали
     * @param y пиксель по вертикали
     * @return выполнено ли действие (подтверждено callback'ом)
     */
    boolean tap(float x, float y);

    /**
     * Свайп/перетаскивание из точки в точку.
     *
     * <p>Реализация обязана использовать {@code willContinue=true} и продолжение штриха:
     * одна короткая {@code StrokeDescription} даёт только тап-жест, и «перетаскивание»
     * не заработает.
     */
    boolean swipe(float x1, float y1, float x2, float y2, long durationMs);

    /** Системная клавиша (назад/домой/недавние/шторка). */
    boolean globalAction(int action);

    /**
     * Ввод текста в поле, находящееся в фокусе.
     *
     * <p><b>Содержимое не логируется никогда.</b> Если поля в фокусе нет — возвращается
     * {@code false}; подставлять текст «в никуда» нельзя.
     */
    boolean setText(String text);
}
