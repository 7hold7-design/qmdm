package com.qmdm.dto.profile;

import lombok.Data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Профиль для переноса между контурами (PE1) и его импорт (PI1).
 *
 * <p>Один тип на оба направления: экспорт отдаёт ровно то, что принимает импорт, поэтому «выгрузил
 * и залил» работает без ручной правки. Идентификаторы <b>не</b> переносятся: на другом контуре
 * профиль создаётся заново (иначе импорт ссылался бы на несуществующие объекты).
 */
@Data
public class ProfileExportDto {

    private String name;
    private String description;
    private Boolean enabled;

    /** field_key → значение (только переопределения). */
    private Map<String, String> settings = new LinkedHashMap<>();

    /** Элементы коллекций (вид, стратегия, ключ, payload). */
    private List<ProfileCollectionItemDto> collections = new ArrayList<>();
}
