package com.qmdm.util;

import java.nio.file.Path;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Безопасное построение имени файла при загрузке — защита от path traversal.
 *
 * <p><b>Почему это отдельный класс.</b> Имя файла приходит от клиента
 * ({@code MultipartFile.getOriginalFilename()}) и является <b>недоверенным вводом</b>.
 * Наивное «взять всё после последней точки» пропускает разделители пути и {@code ..}:
 * имя {@code a.b/../../../../srv/x} давало расширение {@code .b/../../../../srv/x},
 * а {@code Path.resolve(...)} уводил запись <b>за пределы</b> каталога загрузки —
 * то есть произвольную запись файла на диск backend-а. Находка SAST
 * {@code java.spring.security.injection.tainted-file-path} (CWE-23) указывала на тот же
 * путь; здесь закрывается первопричина, а не следствие
 * ({@code 04-security-mdm.md} §2 — «данные клиента недоверенные»).
 *
 * <p><b>Правило.</b> Имя итогового файла <b>не содержит</b> ничего из ввода клиента,
 * кроме расширения, прошедшего строгую проверку «буквы/цифры, ≤ 10 символов».
 * Плюс двойная защита: {@link #resolveWithin(Path, String)} отказывает, если итоговый путь
 * всё же вышел за каталог (эталон — {@code LocalArtifactStorage.resolveSafe}).
 */
public final class SafeFileNamePolicy {

    /** Расширение: точка + 1..10 «безопасных» символов (никаких разделителей пути). */
    private static final Pattern SAFE_EXTENSION = Pattern.compile("^\\.[A-Za-z0-9]{1,10}$");

    private SafeFileNamePolicy() {
    }

    /**
     * Расширение, которое допустимо перенести в имя файла на диске.
     *
     * <p>Возвращается только «точка + буквы/цифры» (в нижнем регистре), иначе — пустая
     * строка. Так отсекаются {@code ../}, {@code \}, {@code %00}, пробелы и прочие
     * попытки управлять путём через имя.
     *
     * @param originalFilename имя из {@code getOriginalFilename()} (может быть {@code null})
     * @return {@code ".apk"} или {@code ""}
     */
    public static String safeExtension(String originalFilename) {
        if (originalFilename == null) {
            return "";
        }
        int dot = originalFilename.lastIndexOf('.');
        if (dot < 0 || dot == originalFilename.length() - 1) {
            return "";
        }
        String extension = originalFilename.substring(dot);
        return SAFE_EXTENSION.matcher(extension).matches() ? extension.toLowerCase(Locale.ROOT) : "";
    }

    /**
     * Имя файла для сохранения: UUID + проверенное расширение.
     *
     * <p>UUID исключает коллизии и делает имя невыводимым из ввода клиента.
     */
    public static String safeFileName(String originalFilename) {
        return UUID.randomUUID() + safeExtension(originalFilename);
    }

    /**
     * Разрешает имя внутри каталога и падает, если итоговый путь выходит за его пределы.
     *
     * @throws IllegalArgumentException если имя пустое, содержит путь наружу или совпадает с корнем
     */
    public static Path resolveWithin(Path directory, String fileName) {
        Path base = directory.toAbsolutePath().normalize();
        Path resolved = base.resolve(fileName).normalize();
        if (fileName == null || fileName.isBlank() || !resolved.startsWith(base) || resolved.equals(base)) {
            throw new IllegalArgumentException("Unsafe file path");
        }
        return resolved;
    }
}
