package com.qmdm.dto.hmdm;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import lombok.Data;

import java.io.IOException;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Set;

/**
 * Опции enrollment, передаваемые устройством ({@code POST /rest/public/sync/configuration/{number}}).
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class DeviceEnrollOptions {
    private String customer;
    private String configuration;

    /**
     * Путь(и) группы для enrollment. Принимаем <b>обе</b> формы: JSON-массив (так шлют наши сборки
     * клиента: {@code "groups":["My Company"]}) и CSV-строку (историческая форма HMDM).
     *
     * <p><b>Почему отдельный десериализатор.</b> Раньше у свойства было три сеттера
     * ({@code String[]}, {@code Set<String>}, {@code String}), и Jackson выбирал <b>строковый</b> —
     * массив от клиента отвергался с {@code Cannot deserialize value of type java.lang.String from
     * Array value} → <b>400 на enrollment</b>. Дефект боевого контура 2026-12-21: при развёртывании
     * по групповому QR (клиент передаёт группу в опциях) устройство не получало конфигурацию —
     * то есть «телефон не принимается», а вместе с конфигурацией не приезжал и APN.
     * Явный десериализатор снимает неоднозначность: форма запроса больше не зависит от того,
     * какой из сеттеров выберет Jackson.
     */
    @JsonDeserialize(using = GroupPathListDeserializer.class)
    private List<String> groups;

    /** Группы в виде набора (для сервиса enrollment). */
    public Set<String> getGroupSet() {
        if (groups == null) {
            return null;
        }
        return new HashSet<>(groups);
    }

    /**
     * Читает {@code groups} как массив <b>или</b> CSV-строку (элемент массива тоже может быть CSV).
     * Пустые элементы отбрасываются; если после нормализации ничего не осталось — {@code null},
     * чтобы «группа не задана» и «задана пустой строкой» не расходились по коду.
     */
    static final class GroupPathListDeserializer extends JsonDeserializer<List<String>> {

        @Override
        public List<String> deserialize(JsonParser parser, DeserializationContext context)
                throws IOException {
            List<String> result = new LinkedList<>();
            if (parser.currentToken() == JsonToken.START_ARRAY) {
                while (parser.nextToken() != JsonToken.END_ARRAY) {
                    appendCsv(result, parser.getValueAsString());
                }
            } else {
                appendCsv(result, parser.getValueAsString());
            }
            return result.isEmpty() ? null : result;
        }

        private static void appendCsv(List<String> target, String raw) {
            if (raw == null) {
                return;
            }
            for (String part : raw.split(",")) {
                String value = part.trim();
                if (!value.isEmpty()) {
                    target.add(value);
                }
            }
        }
    }
}
