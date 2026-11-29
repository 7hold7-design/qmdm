package com.qmdm.dto.geofence;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.Map;

/**
 * Действие, применяемое при входе/выходе из геозоны.
 *
 * <p><b>Данные недоверенные</b> ({@code 04-security-mdm.md} §2): приходят из панели.
 * Здесь только структура; проверку зависимостей «тип ↔ заполненное поле», существование
 * {@code configurationId} и допустимость {@code commandType} выполняет
 * {@code GeofenceService}, а классификацию опасности — {@code GeofenceActionPolicy}.
 *
 * <p>Элемент хранится в JSONB-колонке {@code geofences.actions} (см. {@code V34}).
 * Секретов не содержит: только идентификаторы/типы.
 *
 * <p><b>Важно про сериализацию (дефект №43).</b> DTO персистится как JSONB, а Hibernate
 * выполняет dirty-check через {@code FormatMapperBasedJavaType.deepCopy()}, который равен
 * {@code fromString(toString(value))} — то есть <b>сериализует и тут же десериализует</b>
 * значение штатным Jackson с {@code FAIL_ON_UNKNOWN_PROPERTIES=true}. Поэтому у этого класса
 * <b>не должно быть производных getter-свойств</b> (геттер без соответствующего поля/сеттера):
 * Jackson их пишет в JSON, а обратно прочитать не может → сохранение зоны падает с
 * {@code Could not deserialize string to java type}. Всякий такой геттер помечать
 * {@link JsonIgnore}, а класс — {@link JsonIgnoreProperties}{@code (ignoreUnknown = true)}
 * (устойчивость к «чужим» полям в уже сохранённом JSON).
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class GeofenceAction {

    /** Триггер срабатывания: вход в зону. */
    public static final String TRIGGER_ENTER = "ENTER";

    /** Триггер срабатывания: выход из зоны. */
    public static final String TRIGGER_EXIT = "EXIT";

    /** Применить другую конфигурацию (серверное назначение + push {@code configUpdated}). */
    public static final String TYPE_ASSIGN_CONFIGURATION = "ASSIGN_CONFIGURATION";

    /** Отправить произвольную команду из {@code Command.CommandType}. */
    public static final String TYPE_SEND_COMMAND = "SEND_COMMAND";

    /** Заблокировать экран (= {@code LOCK_DEVICE}, с опциональным текстом причины). */
    public static final String TYPE_LOCK_SCREEN = "LOCK_SCREEN";

    /** Разблокировать экран (= {@code UNLOCK_DEVICE}). */
    public static final String TYPE_UNLOCK_SCREEN = "UNLOCK_SCREEN";

    /** Включить режим киоска (= {@code ENABLE_KIOSK_MODE}). */
    public static final String TYPE_ENABLE_KIOSK = "ENABLE_KIOSK";

    /** Выключить режим киоска (= {@code DISABLE_KIOSK_MODE}). */
    public static final String TYPE_DISABLE_KIOSK = "DISABLE_KIOSK";

    /** Отправить push-сообщение напрямую (без команды) с заданным {@code messageType}. */
    public static final String TYPE_SEND_PUSH = "SEND_PUSH";

    /** {@link #TRIGGER_ENTER} | {@link #TRIGGER_EXIT}. */
    private String trigger;

    /** Тип действия ({@code TYPE_*} этой же сущности). */
    private String actionType;

    /** {@link #TYPE_ASSIGN_CONFIGURATION}: целевая конфигурация. */
    private String configurationId;

    /** {@link #TYPE_SEND_COMMAND}: тип команды ({@code Command.CommandType.name()}). */
    private String commandType;

    /** {@link #TYPE_SEND_COMMAND}: параметры команды (без секретов). */
    private Map<String, Object> parameters;

    /** {@link #TYPE_SEND_PUSH}: тип push-сообщения. */
    private String messageType;

    /** {@link #TYPE_LOCK_SCREEN}: текст причины блокировки. */
    private String lockMessage;

    /** Опциональная задержка перед применением, секунды (по умолчанию 0). */
    private Integer delaySeconds;

    /** Действие можно временно выключить, не удаляя из зоны. */
    private Boolean enabled = true;

    /**
     * Активно ли действие (по умолчанию — да; {@code enabled=false} пропускает).
     *
     * <p><b>{@link JsonIgnore} обязателен.</b> Без него Lombok {@code @Data} + Jackson
     * превращают метод в свойство {@code active} (без поля и сеттера): оно записывалось бы
     * в JSONB, а при обратном чтении Hibernate ({@code fromString(toString(...))}) давало бы
     * ошибку десериализации. Это и был дефект №43.
     */
    @JsonIgnore
    public boolean isActive() {
        return enabled == null || enabled;
    }
}
