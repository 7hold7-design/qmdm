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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Протокол сообщений управления сессии (G10).
 *
 * <p><b>Зачем отдельный класс.</b> Разбор сообщений от панели — это граница с
 * недоверенными данными: канал можно подменить, а панель может прислать мусор. Поэтому
 * разбор вынесен в чистые функции, которые тестируются на JVM, а не «проверяются на глаз»
 * в обработчике сокета.
 *
 * <p><b>Почему Jackson, а не {@code org.json}.</b> {@code org.json} есть в Android, но в
 * JVM-тестах он «не замокан» — вызовы бросают исключение, то есть разбор нельзя было бы
 * проверить тестом. Jackson уже в APK (Retrofit-конвертер) и работает в обоих окружениях.
 *
 * <p><b>Формат.</b> Компактный JSON-объект с полем {@code t} (тип) и координатами
 * в долях экрана ({@code x}, {@code y} в диапазоне {@code 0..1}) — именно нормирование
 * делает сессию независимой от разрешения экрана (1080×2400 против планшета).
 *
 * <p><b>Что здесь принципиально.</b> Координаты приходят <b>нормированными</b>, и их
 * диапазон проверяется: значение вне {@code 0..1} означает «мимо» или подделку, и такой
 * жест выполнять нельзя ({@link RemoteControlPolicy#areCoordinatesValid}).
 */
public final class RemoteControlProtocol {

    /** Версия протокола: позволяет менять формат, не ломая старые клиенты. */
    public static final String VERSION = "1";

    // ================== Типы сообщений от панели ==================

    /** Начало касания: {@code {"t":"down","x":..,"y":..}}. */
    public static final String TYPE_DOWN = "down";

    /**
     * ПРОТАСКИВАНИЕ: {@code {"t":"move","x":..,"y":..,"toX":..,"toY":..,"d":<мс>}}.
     *
     * <p><b>Почему это отдельная команда с целевой точкой, а не поток точек.</b> Панель
     * шлёт ввод через WebSocket с частотой кадров (3 fps), а {@code dispatchGesture}
     * требует <b>целый</b> штрих с известным концом. Если бы {@code move} был «точкой
     * перетаскивания», каждая такая точка выполнялась бы как самостоятельный жест — то есть
     * <b>как тап в случайном месте экрана</b> (в устройстве это могло нажать любую кнопку,
     * включая необратимую). Поэтому протаскивание передаётся <b>одним</b> атомарным
     * сообщением: откуда, куда и за сколько миллисекунд.
     */
    public static final String TYPE_MOVE = "move";

    /** Длительность протаскивания по умолчанию (мс), если панель не задала {@code d}. */
    public static final long DEFAULT_DRAG_MS = 300L;

    /** Границы длительности жеста: мгновенный свайп система не распознаёт, «вечный» — вреден. */
    private static final long MIN_DRAG_MS = 50L;
    private static final long MAX_DRAG_MS = 5000L;

    /**
     * Завершение касания: {@code {"t":"up","x":..,"y":..}}.
     *
     * <p><b>Выполняется как no-op.</b> Прежний обработчик выполнял на {@code up} <b>тап</b>,
     * из-за чего обычное нажатие в панели (down → up) нажимало на устройстве <b>дважды</b>.
     * Двойное нажатие — это уже другое действие (например, вход в элемент вместо выбора),
     * поэтому жест выполняется один раз: на {@code down}.
     */
    public static final String TYPE_UP = "up";

    /** Системная клавиша: {@code {"t":"key","action":"back"}}. */
    public static final String TYPE_KEY = "key";

    /** Ввод текста: {@code {"t":"text","v":"<строка>"}}. */
    public static final String TYPE_TEXT = "text";

    /** Служебный пинг панели (проверка живости). */
    public static final String TYPE_PING = "ping";

    /** Общий mapper: потокобезопасен, создавать экземпляр на каждый вызов незачем. */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private RemoteControlProtocol() {
        // утилитный класс
    }

    /** Разобранная команда ввода. */
    public static final class Command {
        private final String type;
        private final float x;
        private final float y;
        /** Конец протаскивания (только для {@code move}); для прочих — 0. */
        private final float toX;
        private final float toY;
        /** Длительность протаскивания, мс (только для {@code move}). */
        private final long dragMs;
        private final String value;

        Command(String type, float x, float y, String value) {
            this(type, x, y, 0f, 0f, 0L, value);
        }

        Command(String type, float x, float y, float toX, float toY, long dragMs, String value) {
            this.type = type;
            this.x = x;
            this.y = y;
            this.toX = toX;
            this.toY = toY;
            this.dragMs = dragMs;
            this.value = value;
        }

        public String getType() {
            return type;
        }

        public float getX() {
            return x;
        }

        public float getY() {
            return y;
        }

        /** Конец протаскивания по горизонтали (нормированный, только для {@code move}). */
        public float getToX() {
            return toX;
        }

        /** Конец протаскивания по вертикали (нормированный, только для {@code move}). */
        public float getToY() {
            return toY;
        }

        /** Длительность протаскивания, мс. */
        public long getDragMs() {
            return dragMs;
        }

        /** Значение: код клавиши или текст (в логи не попадает). */
        public String getValue() {
            return value;
        }

        /** Команда требует координат (тап/протаскивание). */
        public boolean hasCoordinates() {
            return TYPE_DOWN.equals(type) || TYPE_MOVE.equals(type) || TYPE_UP.equals(type);
        }
    }

    /**
     * Проверяет и приводит длительность жеста к допустимому диапазону.
     *
     * <p>Нужна, потому что длительность приходит из сети: без зажима панель могла бы
     * потребовать жест «на 10 минут» и занять устройство одним касанием.
     */
    public static long sanitizeDragMs(long requestedMs) {
        if (requestedMs <= 0) {
            return DEFAULT_DRAG_MS;
        }
        return Math.min(Math.max(requestedMs, MIN_DRAG_MS), MAX_DRAG_MS);
    }

    /**
     * Собирает сообщение «тап» (для панели/тестов — единый источник формата).
     *
     * <p>Сборка живёт рядом с разбором намеренно: иначе формат неизбежно разъедется, и
     * ошибка проявится уже как «жест не туда» на живом устройстве.
     */
    public static String tapMessage(float normalizedX, float normalizedY) {
        return coordinatesMessage(TYPE_DOWN, normalizedX, normalizedY);
    }

    /** Собирает сообщение «протаскивание» от точки к точке. */
    public static String dragMessage(float fromX, float fromY, float toX, float toY, long durationMs) {
        try {
            ObjectNode json = MAPPER.createObjectNode();
            json.put("t", TYPE_MOVE);
            json.put("x", fromX);
            json.put("y", fromY);
            json.put("toX", toX);
            json.put("toY", toY);
            json.put("d", sanitizeDragMs(durationMs));
            return MAPPER.writeValueAsString(json);
        } catch (Exception e) {
            return null;
        }
    }

    /** Собирает сообщение системной клавиши. */
    public static String keyMessage(String action) {
        try {
            ObjectNode json = MAPPER.createObjectNode();
            json.put("t", TYPE_KEY);
            json.put("action", action);
            return MAPPER.writeValueAsString(json);
        } catch (Exception e) {
            return null;
        }
    }

    /** Собирает сообщение ввода текста. Содержимое в логи не попадает никогда. */
    public static String textMessage(String text) {
        try {
            ObjectNode json = MAPPER.createObjectNode();
            json.put("t", TYPE_TEXT);
            json.put("v", text == null ? "" : text);
            return MAPPER.writeValueAsString(json);
        } catch (Exception e) {
            return null;
        }
    }

    private static String coordinatesMessage(String type, float normalizedX, float normalizedY) {
        if (!RemoteControlPolicy.areCoordinatesValid(normalizedX, normalizedY)) {
            return null;
        }
        try {
            ObjectNode json = MAPPER.createObjectNode();
            json.put("t", type);
            json.put("x", normalizedX);
            json.put("y", normalizedY);
            return MAPPER.writeValueAsString(json);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Разбирает сообщение панели.
     *
     * <p>Возвращает {@code null} на любом сомнении: неизвестный тип, битый JSON, отсутствие
     * обязательного поля. Молча «догадываться», что имел в виду отправитель, нельзя —
     * это управление чужим устройством.
     */
    public static Command parse(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        try {
            JsonNode json = MAPPER.readTree(raw);
            if (json == null || !json.isObject()) {
                return null;
            }
            String type = json.hasNonNull("t") ? json.get("t").asText() : null;
            if (type == null) {
                return null;
            }
            switch (type) {
                case TYPE_DOWN:
                case TYPE_UP: {
                    // Координаты обязательны: без них жест «в никуда».
                    if (!json.has("x") || !json.has("y")) {
                        return null;
                    }
                    float x = (float) json.get("x").asDouble(Double.NaN);
                    float y = (float) json.get("y").asDouble(Double.NaN);
                    if (!RemoteControlPolicy.areCoordinatesValid(x, y)) {
                        return null;
                    }
                    return new Command(type, x, y, null);
                }
                case TYPE_MOVE: {
                    // У протаскивания обязательны ОБЕ точки: у сообщения с одной точкой нет
                    // конца жеста, и выполнить его можно только «тапом наугад» — то есть
                    // нажать случайную кнопку. Такое сообщение отклоняется целиком.
                    if (!json.has("x") || !json.has("y")
                            || !json.has("toX") || !json.has("toY")) {
                        return null;
                    }
                    float fromX = (float) json.get("x").asDouble(Double.NaN);
                    float fromY = (float) json.get("y").asDouble(Double.NaN);
                    float toX = (float) json.get("toX").asDouble(Double.NaN);
                    float toY = (float) json.get("toY").asDouble(Double.NaN);
                    if (!RemoteControlPolicy.areCoordinatesValid(fromX, fromY)
                            || !RemoteControlPolicy.areCoordinatesValid(toX, toY)) {
                        return null;
                    }
                    long dragMs = json.has("d") ? json.get("d").asLong(0L) : 0L;
                    return new Command(type, fromX, fromY, toX, toY, sanitizeDragMs(dragMs), null);
                }
                case TYPE_KEY: {
                    String action = json.hasNonNull("action") ? json.get("action").asText() : null;
                    if (action == null || action.isEmpty()) {
                        return null;
                    }
                    return new Command(type, -1f, -1f, action);
                }
                case TYPE_TEXT: {
                    String value = json.hasNonNull("v") ? json.get("v").asText() : "";
                    // Текст передаётся как есть, но здесь он только «несётся» к приёмнику;
                    // в логи он не попадает никогда (04-security-mdm.md §1.2).
                    return new Command(type, -1f, -1f, value == null ? "" : value);
                }
                case TYPE_PING:
                    return new Command(type, -1f, -1f, null);
                default:
                    // Неизвестный тип — не ошибка (сервер может быть новее), но и не команда.
                    return null;
            }
        } catch (Exception e) {
            // Битый JSON: не «догадываемся», а отказываемся выполнять.
            return null;
        }
    }

    /** Собирает служебное сообщение «кадр отправлен» (для диагностики на панели). */
    public static String frameSentMessage(long sequence, int width, int height) {
        try {
            ObjectNode json = MAPPER.createObjectNode();
            json.put("t", "frame");
            json.put("seq", sequence);
            json.put("w", width);
            json.put("h", height);
            return MAPPER.writeValueAsString(json);
        } catch (Exception e) {
            // Недостижимо для простых типов, но контракт требует корректного поведения.
            return null;
        }
    }
}
