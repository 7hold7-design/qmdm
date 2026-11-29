package com.qmdm.dto;

import lombok.Data;

/**
 * Перемещение узла дерева групп: указание нового родителя.
 *
 * <p>Отдельный DTO (а не {@link GroupRequest}) намеренно: у перемещения ровно один смысл —
 * структура, и он выражается явно. {@code parentId == null} здесь означает «в корень»,
 * тогда как в PUT отсутствие поля не должно ничего двигать.
 */
@Data
public class GroupMoveRequest {

    /** Новый родитель; {@code null}/пусто — перенос в корень. */
    private String parentId;
}
