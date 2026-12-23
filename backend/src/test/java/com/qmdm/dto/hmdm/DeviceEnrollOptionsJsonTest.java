package com.qmdm.dto.hmdm;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты разбора опций enrollment ({@link DeviceEnrollOptions}).
 *
 * <p><b>Что защищают.</b> Дефект боевого контура 2026-12-21: клиент присылает {@code groups}
 * <b>массивом</b> ({@code "groups":["My Company"]}), а DTO имел несколько сеттеров, и Jackson
 * выбирал строковый — запрос падал с {@code Cannot deserialize value of type java.lang.String from
 * Array value} → <b>400 на enrollment</b>, и устройство не получало конфигурацию (вместе с ней —
 * APN). Тест фиксирует обе поддерживаемые формы: массив (наши сборки) и CSV (историческая форма
 * HMDM). Проверка идёт «строгим» {@code ObjectMapper} без Spring — так же, как это делает
 * MVC-конвертер backend.
 */
class DeviceEnrollOptionsJsonTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("groups массивом (так шлёт клиент) принимается — это был 400 на enrollment")
    void groupArrayIsAccepted() throws Exception {
        DeviceEnrollOptions options = mapper.readValue(
                "{\"customer\":\"\",\"configuration\":null,\"groups\":[\"My Company\"]}",
                DeviceEnrollOptions.class);

        assertEquals(List.of("My Company"), options.getGroups());
        assertEquals(Set.of("My Company"), options.getGroupSet());
    }

    @Test
    @DisplayName("Путь группы со слэшем и пробелами сохраняется как есть")
    void groupPathWithSlashIsKept() throws Exception {
        DeviceEnrollOptions options = mapper.readValue(
                "{\"groups\":[\"My Company/Sales Devices\"]}", DeviceEnrollOptions.class);

        assertEquals(List.of("My Company/Sales Devices"), options.getGroups());
    }

    @Test
    @DisplayName("Несколько групп массивом (обратная совместимость с HMDM-поведением)")
    void multipleGroupsAsArray() throws Exception {
        DeviceEnrollOptions options = mapper.readValue(
                "{\"groups\":[\"Sales\",\"Kiosks\"]}", DeviceEnrollOptions.class);

        assertEquals(List.of("Sales", "Kiosks"), options.getGroups());
    }

    @Test
    @DisplayName("CSV-строка (историческая форма) тоже принимается")
    void csvStringIsAccepted() throws Exception {
        DeviceEnrollOptions options = mapper.readValue(
                "{\"groups\":\"Sales, Kiosks\"}", DeviceEnrollOptions.class);

        assertEquals(List.of("Sales", "Kiosks"), options.getGroups());
    }

    @Test
    @DisplayName("Элемент массива может быть CSV — разбирается так же")
    void csvInsideArray() throws Exception {
        DeviceEnrollOptions options = mapper.readValue(
                "{\"groups\":[\"Sales, Kiosks\"]}", DeviceEnrollOptions.class);

        assertEquals(List.of("Sales", "Kiosks"), options.getGroups());
    }

    @Test
    @DisplayName("Пустые элементы и пустые строки отбрасываются, «ничего» = null")
    void emptyValuesBecomeNull() throws Exception {
        DeviceEnrollOptions options = mapper.readValue(
                "{\"groups\":[\"\", \"  \"]}", DeviceEnrollOptions.class);

        assertNull(options.getGroups());
        assertNull(options.getGroupSet());
    }

    @Test
    @DisplayName("Отсутствие поля и явный null — группа не задана")
    void missingAndNullAreTolerated() throws Exception {
        assertNull(mapper.readValue("{}", DeviceEnrollOptions.class).getGroups());
        assertNull(mapper.readValue("{\"groups\":null}", DeviceEnrollOptions.class).getGroups());
    }

    @Test
    @DisplayName("Неизвестные поля не ломают разбор (клиент может слать больше)")
    void unknownFieldsAreIgnored() throws Exception {
        DeviceEnrollOptions options = mapper.readValue(
                "{\"groups\":[\"Sales\"],\"someNewField\":{\"a\":1}}", DeviceEnrollOptions.class);

        assertTrue(options.getGroups().contains("Sales"));
    }
}