package com.qmdm.controller;

import com.qmdm.dto.DeleteFileRequest;
import com.qmdm.dto.FileUploadResponse;
import com.qmdm.service.ApkInspectionService;
import com.qmdm.service.AuditService;
import com.qmdm.service.FileService;
import com.qmdm.util.SafeFileNamePolicy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/files")
@RequiredArgsConstructor
@Slf4j
public class FileUploadController {

    @Value("${qmdm.files.upload-dir:uploads}")
    private String uploadDir;

    /**
     * Базовый URL раздачи файлов (например, {@code https://qmdm.qrity.kz/files}).
     *
     * <p>Значение обязано приходить из конфигурации ({@code application.yml}:
     * {@code ${FILE_BASE_URL:${SERVER_URL}/files}}). Inline-дефолт
     * {@code http://localhost:8080/files} убран: он «работал» только случайно (yml всегда
     * задавал значение), но вводил в заблуждение при чтении кода — при отсутствии
     * свойства лучше упасть на старте, чем писать в БД нерабочие ссылки.
     */
    @Value("${qmdm.files.base-url}")
    private String baseUrl;

    private final FileService fileService;
    /**
     * Определение метаданных загруженного файла: одиночный APK <b>или</b> контейнер
     * {@code .apks/.xapk/.apkm} (метаданные берутся из base-APK внутри контейнера).
     */
    private final ApkInspectionService apkInspectionService;
    /** Загрузка APK = распространение кода на парк — факт обязан быть в аудите. */
    private final AuditService auditService;

    /**
     * Результат сохранения: публичный ответ + <b>фактический путь</b> на диске.
     *
     * <p>Путь возвращается явно, чтобы вызывающий код не «восстанавливал» его из строки URL:
     * такая реконструкция зависела бы от формата {@code baseUrl} и снова строила путь из
     * данных ответа (находка SAST {@code tainted-file-path}).
     */
    private record StoredFile(FileUploadResponse response, Path path) {}

    /**
     * Стриминговая запись + стриминговый checksum.
     * Ни file.getBytes(), ни Files.readAllBytes() — heap не трогаем.
     *
     * <p><b>Имя файла не выводится из ввода клиента</b> (кроме строго проверенного
     * расширения) — {@link SafeFileNamePolicy}. Прежний код брал «всё после последней
     * точки», а вместе с ним разделители пути и {@code ..}, из-за чего запись могла уйти
     * за пределы каталога загрузки (CWE-23, {@code 04-security-mdm.md} §2).
     */
    private StoredFile uploadFileInternal(MultipartFile file, String subDir) throws IOException {
        Path uploadPath = Paths.get(uploadDir, subDir).toAbsolutePath().normalize();
        if (!Files.exists(uploadPath)) {
            Files.createDirectories(uploadPath);
        }

        String fileName = SafeFileNamePolicy.safeFileName(file.getOriginalFilename());
        // Двойная защита: даже при ошибке политики путь обязан остаться внутри каталога.
        Path filePath = SafeFileNamePolicy.resolveWithin(uploadPath, fileName);

        // 1) запись: MultipartFile → Path стримом
        try (InputStream in = file.getInputStream()) {
            Files.copy(in, filePath, StandardCopyOption.REPLACE_EXISTING);
        }

        // 2) checksum: тоже стримом (MessageDigest), в heap только 8KB буфер.
        // SHA-256, а не MD5: MD5 известен коллизиями (находка MobSF «MD5 is a weak hash»).
        // Клиент выбирает алгоритм по длине значения (64 hex — SHA-256, 32 hex — старый MD5),
        // поэтому уже сохранённые конфигурации продолжают работать.
        String checksum;
        try (InputStream in = Files.newInputStream(filePath)) {
            checksum = DigestUtils.sha256Hex(in);
        }

        String url = baseUrl + "/" + subDir + "/" + fileName;
        return new StoredFile(new FileUploadResponse(url, checksum), filePath);
    }

    @PostMapping("/upload")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<FileUploadResponse> uploadFile(@RequestParam("file") MultipartFile file) {
        try {
            FileUploadResponse uploaded = uploadFileInternal(file, "uploads").response();
            auditUpload(uploaded, file, "uploads");
            return ResponseEntity.ok(uploaded);
        } catch (IOException e) {
            throw new RuntimeException("File upload failed", e);
        }
    }

    @PostMapping("/upload-apk")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<FileUploadResponse> uploadApk(@RequestParam("file") MultipartFile file) {
        try {
            FileUploadResponse uploaded = uploadFileInternal(file, "apk").response();
            auditUpload(uploaded, file, "apk");
            return ResponseEntity.ok(uploaded);
        } catch (IOException e) {
            throw new RuntimeException("APK upload failed", e);
        }
    }

    /**
     * Загрузка приложения + определение метаданных.
     *
     * <p>Принимает <b>и одиночный APK, и контейнер</b> {@code .apks/.xapk/.apkm}
     * (split-пакеты: AAB/bundletool, APKPure, APKMirror). Для контейнера метаданные
     * (пакет, имя, версия, код) и signature checksum определяются по его base-APK —
     * панель заполняет поля так же, как для одиночного APK.
     *
     * <p>Дополнительно возвращаются {@code bundle}, {@code splitCount} и {@code archType}
     * (best-effort из имён split-ов). Форма маршрута не меняется — расширение ответа аддитивно.
     */
    @PostMapping("/upload-apk-info")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<Map<String, Object>> uploadApkInfo(@RequestParam("file") MultipartFile file) {
        try {
            StoredFile stored = uploadFileInternal(file, "apk");
            FileUploadResponse uploaded = stored.response();
            auditUpload(uploaded, file, "apk");

            // Путь берём прямо из результата сохранения — не «восстанавливаем» его из URL.
            Path savedPath = stored.path();

            Map<String, Object> response = new HashMap<>();
            response.put("url", uploaded.getUrl());
            response.put("checksum", uploaded.getChecksum());
            response.put("fileSize", file.getSize());

            // Разбор — best-effort: файл уже сохранён; при сбое админ заполнит поля руками.
            ApkInspectionService.ApkMetadata meta = apkInspectionService.inspect(savedPath);
            response.put("bundle", meta.bundle());
            response.put("splitCount", meta.splitCount());
            if (meta.packageName() != null) response.put("packageName", meta.packageName());
            if (meta.appName() != null) response.put("name", meta.appName());
            if (meta.versionName() != null) response.put("version", meta.versionName());
            if (meta.versionCode() != null) response.put("versionCode", meta.versionCode());
            if (meta.archType() != null) response.put("archType", meta.archType());
            if (meta.signatureChecksum() != null) response.put("signatureChecksum", meta.signatureChecksum());

            // Launcher-иконка из APK: сохраняем рядом и отдаём публичный URL. Ошибка иконки
            // загрузку не роняет — поля просто не будет (см. ApkInspectionService.readIcon).
            if (meta.iconBytes() != null && meta.iconExt() != null) {
                String iconUrl = saveIconFile(meta.iconBytes(), meta.iconExt());
                if (iconUrl != null) {
                    response.put("iconUrl", iconUrl);
                }
            }

            return ResponseEntity.ok(response);
        } catch (IOException e) {
            throw new RuntimeException("APK upload failed", e);
        }
    }

    /**
     * Сохраняет извлечённую launcher-иконку в каталог загрузок и возвращает её публичный URL.
     *
     * <p>Имя файла строится {@link SafeFileNamePolicy} (UUID + проверенное расширение) — ничего
     * из ввода клиента в путь не попадает ({@code 04-security-mdm.md} §2). Пишется стримингово
     * ({@code Files.write}), heap не задействуется лишний раз. При сбое возвращает {@code null}
     * (иконка — необязательное украшение, загрузка APK важнее).
     */
    private String saveIconFile(byte[] bytes, String ext) {
        try {
            String fileName = SafeFileNamePolicy.safeFileName("icon." + ext);
            Path iconDir = Paths.get(uploadDir, "apk").toAbsolutePath().normalize();
            Files.createDirectories(iconDir);
            Path iconPath = SafeFileNamePolicy.resolveWithin(iconDir, fileName);
            Files.write(iconPath, bytes);
            return baseUrl + "/apk/" + fileName;
        } catch (IOException e) {
            log.warn("Failed to save APK icon: {}", e.getMessage());
            return null;
        }
    }

    @DeleteMapping("/delete")
    @PreAuthorize("hasAuthority('device:write')")
    public ResponseEntity<Void> deleteFile(@RequestBody DeleteFileRequest request) {
        fileService.deleteFileByUrl(request.getUrl());
        auditService.record(AuditService.ACTION_DELETE, AuditService.ENTITY_FILE,
                fileNameFromUrl(request.getUrl()), Map.of("url", nullSafe(request.getUrl())));
        return ResponseEntity.ok().build();
    }

    /**
     * Запись факта загрузки файла. В {@code entityId} — только <b>имя файла</b>
     * (короткое, UUID + расширение): колонка {@code audit_log.entity_id} ограничена
     * 160 символами. Полный URL — в {@code details} (jsonb). Секретов нет.
     */
    private void auditUpload(FileUploadResponse uploaded, MultipartFile file, String subDir) {
        Map<String, Object> details = new HashMap<>();
        details.put("url", nullSafe(uploaded.getUrl()));
        details.put("subDir", subDir);
        details.put("size", file.getSize());
        auditService.record(AuditService.ACTION_UPLOAD, AuditService.ENTITY_FILE,
                fileNameFromUrl(uploaded.getUrl()), details);
    }

    /** Имя файла из URL (последний сегмент) — компактный идентификатор для аудита. */
    private static String fileNameFromUrl(String url) {
        if (url == null || url.isBlank()) return null;
        int slash = url.lastIndexOf('/');
        String name = slash >= 0 ? url.substring(slash + 1) : url;
        if (name.isBlank()) return null;
        return name.length() > 160 ? name.substring(0, 160) : name;
    }

    private static String nullSafe(String s) { return s == null ? "" : s; }
}
