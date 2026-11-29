package com.qmdm.dto.geofence;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.type.CollectionType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Регрессия по дефекту №43: сохранение геозоны на проде падало с
 * {@code Could not deserialize string to java type: java.util.List<GeofenceAction>}.
 *
 * <p><b>Причина.</b> {@code GeofenceAction} персистится как JSONB, а Hibernate при dirty-check
 * вызывает {@code FormatMapperBasedJavaType.deepCopy()} = {@code fromString(toString(value))},
 * то есть сериализует и сразу десериализует значение <b>штатным Jackson</b>. У штатного
 * {@code JacksonJsonFormatMapper} включён {@code FAIL_ON_UNKNOWN_PROPERTIES}, а рукописный
 * {@code isActive()} под Lombok {@code @Data} давал лишнее свойство {@code active} (геттер без
 * поля/сеттера): оно попадало в JSON и не читалось обратно.
 *
 * <p><b>Почему это не ловилось обычными тестами.</b> DTO-тесты и Spring MVC-конвертер используют
 * лояльный {@code ObjectMapper} (без {@code FAIL_ON_UNKNOWN_PROPERTIES}), поэтому лишнее свойство
 * там безвредно. Падает только путь Hibernate.
 *
 * <p>Тест намеренно использует <b>строгий</b> {@code ObjectMapper} (как у Hibernate), чтобы
 * дефект не мог вернуться незамеченным.
 */
class GeofenceActionJsonTest {

    /** Строгий mapper — точно как {@code JacksonJsonFormatMapper} (FAIL_ON_UNKNOWN_PROPERTIES=true). */
    private static ObjectMapper hibernateLikeMapper() {
        return new ObjectMapper();
    }

    private static CollectionType listType(ObjectMapper mapper) {
        return mapper.getTypeFactory().constructCollectionType(List.class, GeofenceAction.class);
    }

    private static GeofenceAction pushAction() {
        GeofenceAction a = new GeofenceAction();
        a.setTrigger(GeofenceAction.TRIGGER_EXIT);
        a.setActionType(GeofenceAction.TYPE_SEND_PUSH);
        a.setMessageType("configUpdated");
        return a;
    }

    @Test
    @DisplayName("Сериализация НЕ добавляет производное свойство 'active' (исправление дефекта №43)")
    void serializationHasNoDerivedActive() throws Exception {
        String json = hibernateLikeMapper().writeValueAsString(List.of(pushAction()));
        assertFalse(json.contains("\"active\""),
                "производное свойство 'active' не должно попадать в JSONB: " + json);
        assertTrue(json.contains("\"actionType\""));
        assertTrue(json.contains("\"trigger\""));
    }

    @Test
    @DisplayName("Строгий ObjectMapper (путь Hibernate) читает сериализованный список — round-trip")
    void strictRoundTripSucceeds() throws Exception {
        ObjectMapper mapper = hibernateLikeMapper();
        String json = mapper.writeValueAsString(List.of(pushAction()));
        List<GeofenceAction> parsed = mapper.readValue(json, listType(mapper));
        assertEquals(1, parsed.size());
        assertEquals(GeofenceAction.TYPE_SEND_PUSH, parsed.get(0).getActionType());
        assertEquals(GeofenceAction.TRIGGER_EXIT, parsed.get(0).getTrigger());
        assertEquals("configUpdated", parsed.get(0).getMessageType());
    }

    @Test
    @DisplayName("Строгий mapper читает старый JSON с 'active' — обратная совместимость (@JsonIgnoreProperties)")
    void strictMapperToleratesLegacyActive() throws Exception {
        // Так выглядел бы JSON, сохранённый старой (дефектной) версией: с лишним 'active'.
        String legacyJson = "[{\"trigger\":\"EXIT\",\"actionType\":\"SEND_PUSH\","
                + "\"messageType\":\"configUpdated\",\"enabled\":true,\"active\":true}]";
        ObjectMapper mapper = hibernateLikeMapper();
        // ignoreUnknown=true на DTO — читаемо и после исправления (обратная совместимость JSONB).
        List<GeofenceAction> parsed = mapper.readValue(legacyJson, listType(mapper));
        assertEquals(1, parsed.size());
        assertEquals(GeofenceAction.TYPE_SEND_PUSH, parsed.get(0).getActionType());
    }

    @Test
    @DisplayName("isActive() по-прежнему работает как бизнес-метод (не сломан @JsonIgnore)")
    void isActiveStillWorks() {
        GeofenceAction a = pushAction();
        assertTrue(a.isActive());
        a.setEnabled(false);
        assertFalse(a.isActive());
        a.setEnabled(null);
        assertTrue(a.isActive(), "null трактуется как «активно»");
    }
}
