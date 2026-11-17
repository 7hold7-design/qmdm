package com.qmdm.service.artifact;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.regex.Pattern;

/**
 * Локальное хранилище артефактов: каталог на volume backend (B3).
 *
 * <p><b>Почему отдельный каталог, а не существующий {@code uploads}.</b> Публичная
 * раздача {@code /files/**} отдаёт <b>всё</b> содержимое {@code /app/uploads} без
 * авторизации (см. {@code WebConfig}). Скриншот экрана — приватные данные рабочего
 * места, поэтому артефакты лежат в {@code /app/artifacts} и отдаются только через
 * {@code GET /api/artifacts/{id}/content} под JWT. Это инвариант; при изменении
 * конфигурации каталогов его нужно сохранить.
 *
 * <p><b>Защита от path traversal.</b> Ключ объекта — имя файла в корне, без
 * подкаталогов. Любой ключ, содержащий разделители, {@code ..} или начинающийся с
 * {@code /}, отвергается ещё до обращения к файловой системе, а итоговый путь
 * дополнительно проверяется на принадлежность корню ({@code 04-security-mdm.md} §2.4).
 */
@Slf4j
@Component
public class LocalArtifactStorage implements ArtifactStorage {

    /** Допустимые ключи: буквы/цифры/точка/дефис/подчёркивание, без разделителей пути. */
    private static final Pattern SAFE_KEY = Pattern.compile("^[A-Za-z0-9._-]{1,128}$");

    private final Path root;

    public LocalArtifactStorage(@Value("${qmdm.artifacts.storage-dir:artifacts}") String storageDir) {
        this.root = Paths.get(storageDir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
            log.info("Artifact storage root: {}", root);
        } catch (IOException e) {
            // Не роняем контекст: при недоступном каталоге операции вернут понятную ошибку,
            // а приложение сможет подняться (важно для диагностики на боевом контуре).
            log.error("Failed to create artifact storage directory {}: {}", root, e.getMessage());
        }
    }

    @Override
    public boolean exists(String storageKey) {
        Path path = resolveSafe(storageKey);
        return path != null && Files.isRegularFile(path);
    }

    @Override
    public long size(String storageKey) {
        Path path = resolveSafe(storageKey);
        if (path == null) return -1;
        try {
            return Files.size(path);
        } catch (IOException e) {
            return -1;
        }
    }

    @Override
    public String store(String storageKey, InputStream content) throws IOException {
        Path path = resolveSafe(storageKey);
        if (path == null) {
            throw new IOException("Invalid storage key");
        }
        // Пишем во временный файл и атомарно переносим: прерванная выгрузка не оставит
        // «половину» под финальным ключом, которую можно случайно отдать администратору.
        Path temp = Files.createTempFile(root, ".upload-", ".part");
        try {
            Files.copy(content, temp, StandardCopyOption.REPLACE_EXISTING);
            Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            Files.deleteIfExists(temp);
            throw e;
        }
        return storageKey;
    }

    @Override
    public InputStream open(String storageKey) throws IOException {
        Path path = resolveSafe(storageKey);
        if (path == null || !Files.isRegularFile(path)) {
            throw new IOException("Artifact not found");
        }
        return Files.newInputStream(path);
    }

    @Override
    public void delete(String storageKey) throws IOException {
        Path path = resolveSafe(storageKey);
        if (path != null) {
            Files.deleteIfExists(path);
        }
    }

    @Override
    public Path root() {
        return root;
    }

    /**
     * Разрешает ключ в путь внутри корня или {@code null}, если ключ/путь недопустимы.
     * Проверка двойная: формат ключа и принадлежность итогового пути корню.
     */
    private Path resolveSafe(String storageKey) {
        if (storageKey == null || !SAFE_KEY.matcher(storageKey).matches()) {
            log.warn("Rejected unsafe artifact storage key");
            return null;
        }
        Path resolved = root.resolve(storageKey).normalize();
        if (!resolved.startsWith(root) || resolved.equals(root)) {
            log.warn("Rejected artifact path outside storage root");
            return null;
        }
        return resolved;
    }
}
