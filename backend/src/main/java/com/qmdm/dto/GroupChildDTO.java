package com.qmdm.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Короткая ссылка на узел дерева групп (id + имя) — для полей {@code children} и выбора родителя
 * в панели: полный {@link GroupDTO} здесь не нужен и раздувал бы ответ.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class GroupChildDTO {
    private String id;
    private String name;
}
