package com.qmdm.service.profile;

import java.util.List;

/**
 * Общие метаданные поля профиля — то, что нужно и валидации, и схеме формы панели.
 *
 * <p>Реализуется обоими реестрами: {@link ProfileFieldRegistry.Field} (поля, уходящие устройству,
 * {@code ServerConfig}) и {@code PolicyFieldRegistry.Field} (поля, которые читает только сервер,
 * {@code Configuration}). Панель строит редактор из объединённого списка
 * ({@code ProfileFieldCatalog}), поэтому «схема в UI» и «белый список на сервере» — один источник.
 */
public interface ProfileFieldSpec {

    String key();

    String label();

    String section();

    /** {@code BOOL} | {@code INT} | {@code STRING} | {@code ENUM}. */
    ProfileFieldRegistry.Type type();

    /** Опасное поле (Phase 2): ADMIN + подтверждение + только уровень отдельного устройства. */
    boolean dangerous();

    /** Поле — адрес: принимается только {@code http(s)://}. */
    boolean url();

    Integer min();

    Integer max();

    Integer maxLength();

    /** Для {@code ENUM}: допустимые значения. */
    List<String> allowed();

    /** Подсказка администратору (формат, смысл, ограничения). */
    String hint();

    /** Шаблон значения (или {@code null}). */
    String pattern();
}
