package com.qmdm.util;

import com.qmdm.model.DeviceArtifact;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Читаемое имя файла артефакта для {@code Content-Disposition} (скачивание из панели).
 *
 * <p><b>Зачем отдельный класс.</b> Имя формировалось прямо в контроллере из
 * {@code originalName}: снимок сохранялся как {@code screenshot.png} — без привязки к
 * устройству и времени, поэтому при нескольких снимках подряд администратор не мог понять,
 * какой файл к какому устройству относится. Здесь имя строится из <b>вида артефакта,
 * имени устройства и времени получения</b>: {@code screenshot-<устройство>-<yyyyMMdd-HHmmss>.png}.
 *
 * <p><b>Значение попадает в HTTP-заголовок</b>, поэтому из него вычищаются кавычки,
 * переводы строк и разделители пути — иначе имя стало бы точкой инъекции заголовка
 * ({@code 04-security-mdm.md} §2.4). Имя устройства — недоверенный (пользовательский) ввод,
 * поэтому фильтруется целиком, а расширение берётся только «буквы/цифры».
 *
 * <p>Класс чистый (без Spring и БД): формат имён покрыт unit-тестами.
 */
public final class ArtifactFilenamePolicy {

    /** Время получения артефакта: локальное стенное время сервера, компактно и без разделителей. */
    private static final DateTimeFormatter TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    /** Предел длины «основы» имени (без расширения): имя устройства может быть длинным. */
    private static final int MAX_STEM_LENGTH = 110;

    /**
     * Допустимые символы: буквы (в т.ч. кириллица), цифры, пробел и немного безобидной
     * пунктуации. Всё остальное (включая {@code "}, {@code \}, {@code /}, перевод строки)
     * заменяется подчёркиванием.
     */
    private static final String UNSAFE_CHARS = "[^\\p{L}\\p{N} ._()\\[\\]-]";

    private ArtifactFilenamePolicy() {
    }

    /**
     * Собирает имя файла для скачивания.
     *
     * @param kind         {@link DeviceArtifact#KIND_SCREENSHOT} | {@link DeviceArtifact#KIND_PULLED_FILE}
     * @param originalName исходное имя с устройства (для файлов сохраняется как основа)
     * @param mime         тип содержимого (даёт расширение, если его нет в имени)
     * @param deviceName   имя устройства (fallback — {@code deviceId})
     * @param timestamp    время получения артефакта ({@code null} — отметка не добавляется)
     * @return безопасное читаемое имя, напр.
     *         {@code screenshot-Test-Device-20261204-153000.png}
     */
    public static String build(String kind, String originalName, String mime,
                               String deviceName, LocalDateTime timestamp) {
        boolean screenshot = DeviceArtifact.KIND_SCREENSHOT.equals(kind);

        String base = screenshot ? "screenshot" : baseName(originalName);
        if (base == null || base.isBlank()) {
            base = screenshot ? "screenshot" : "file";
        }

        StringBuilder raw = new StringBuilder(sanitize(base));
        String device = sanitize(deviceName);
        if (!device.isBlank()) {
            raw.append('-').append(device);
        }
        if (timestamp != null) {
            raw.append('-').append(timestamp.format(TIMESTAMP));
        }

        String stem = truncate(raw.toString().trim(), MAX_STEM_LENGTH);
        if (stem.isBlank()) {
            stem = "artifact";
        }
        return stem + "." + extension(originalName, mime, screenshot);
    }

    /** Расширение: из исходного имени, иначе из MIME, иначе — {@code png}/{@code bin}. */
    static String extension(String originalName, String mime, boolean screenshot) {
        String fromName = extensionFromName(originalName);
        if (fromName != null) {
            return fromName;
        }
        String type = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
        if (type.contains("png")) return "png";
        if (type.contains("jpeg") || type.contains("jpg")) return "jpg";
        if (type.contains("webp")) return "webp";
        if (type.contains("gif")) return "gif";
        if (type.contains("pdf")) return "pdf";
        return screenshot ? "png" : "bin";
    }

    /** Расширение из имени файла: только «буквы/цифры», 1..10 символов. */
    private static String extensionFromName(String name) {
        if (name == null) {
            return null;
        }
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) {
            return null;
        }
        String ext = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        return ext.matches("[a-z0-9]{1,10}") ? ext : null;
    }

    /** Имя файла без каталога и расширения (для выгруженных файлов: {@code /sdcard/x/report.pdf} → {@code report}). */
    private static String baseName(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String cleaned = name.replace('\\', '/');
        int slash = cleaned.lastIndexOf('/');
        if (slash >= 0) {
            cleaned = cleaned.substring(slash + 1);
        }
        int dot = cleaned.lastIndexOf('.');
        if (dot > 0) {
            cleaned = cleaned.substring(0, dot);
        }
        return cleaned;
    }

    private static String sanitize(String value) {
        if (value == null) {
            return "";
        }
        return value.replaceAll(UNSAFE_CHARS, "_").replaceAll("\\s+", " ").trim();
    }

    private static String truncate(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }
}
