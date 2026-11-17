package com.qmdm.dto.artifact;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * Снимок каталога, присылаемый устройством (B3):
 * {@code PUT /rest/plugins/devicefiles/list/{number}}.
 *
 * <p><b>Количество записей ограничено сервером</b> ({@link #MAX_ENTRIES}): каталог
 * {@code /sdcard} может содержать десятки тысяч файлов, и без лимита одно устройство
 * положило бы и БД, и панель. Устройство само обрезает список и ставит
 * {@code truncated = true}.
 *
 * <p>Путь тоже приходит от устройства и потому недоверенный: сервер проверяет длину и
 * отсутствие управляющих символов, а выборка файла для {@code PULL_FILE} дополнительно
 * ограничена белым списком каталогов.
 */
@Data
public class FileListingRequest {

    /** Жёсткий предел числа записей в одном снимке каталога. */
    public static final int MAX_ENTRIES = 2000;

    /** Каталог, который листили на устройстве. */
    @Size(max = 1024, message = "Путь: не более 1024 символов")
    private String path;

    /** Записи каталога. */
    @Valid
    @Size(max = MAX_ENTRIES, message = "Записей в снимке каталога: не более " + MAX_ENTRIES)
    private List<FileEntryDto> entries;

    /** Список обрезан на устройстве по лимиту. */
    private Boolean truncated;
}
