package com.qmdm.service.artifact;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Тесты локального хранилища артефактов (B3).
 *
 * <p><b>Что здесь главное.</b> Ключ объекта приходит в метод как обычная строка, и ошибка
 * вызывающей стороны не должна позволить записать или прочитать файл <b>вне</b> корня
 * хранилища. Тесты фиксируют, что попытки {@code ../}, абсолютного пути и разделителей
 * отвергаются, а не «как-нибудь» разрешаются ({@code 04-security-mdm.md} §2.4).
 */
class LocalArtifactStorageTest {

    @TempDir
    Path tempDir;

    private LocalArtifactStorage storage() {
        return new LocalArtifactStorage(tempDir.toString());
    }

    @Test
    @DisplayName("Ключ с '..' отвергается: выход за корень невозможен")
    void rejectsTraversalKey() throws IOException {
        LocalArtifactStorage storage = storage();

        assertThrows(IOException.class, () -> storage.store("../escape.txt",
                new ByteArrayInputStream("x".getBytes(StandardCharsets.UTF_8))));
        assertFalse(Files.exists(tempDir.getParent().resolve("escape.txt")));
    }

    @Test
    @DisplayName("Ключ с разделителем пути отвергается (запись только в корень)")
    void rejectsKeyWithSeparator() throws IOException {
        LocalArtifactStorage storage = storage();

        assertThrows(IOException.class, () -> storage.store("sub/dir.txt",
                new ByteArrayInputStream("x".getBytes(StandardCharsets.UTF_8))));
        assertThrows(IOException.class, () -> storage.store("sub\\dir.txt",
                new ByteArrayInputStream("x".getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    @DisplayName("Абсолютный путь в ключе отвергается")
    void rejectsAbsoluteKey() {
        LocalArtifactStorage storage = storage();

        assertThrows(IOException.class, () -> storage.store("C:/windows/system32/evil.txt",
                new ByteArrayInputStream("x".getBytes(StandardCharsets.UTF_8))));
        assertThrows(IOException.class, () -> storage.store("/etc/passwd",
                new ByteArrayInputStream("x".getBytes(StandardCharsets.UTF_8))));
    }

    @Test
    @DisplayName("Обычный UUID-ключ: запись, чтение, размер, удаление")
    void storesAndReadsRegularKey() throws IOException {
        LocalArtifactStorage storage = storage();
        byte[] content = "artifact-content".getBytes(StandardCharsets.UTF_8);

        storage.store("abc123def456", new ByteArrayInputStream(content));

        assertTrue(storage.exists("abc123def456"));
        assertEquals(content.length, storage.size("abc123def456"));
        try (InputStream in = storage.open("abc123def456")) {
            assertEquals("artifact-content", new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }

        storage.delete("abc123def456");
        assertFalse(storage.exists("abc123def456"));
    }

    @Test
    @DisplayName("Удаление отсутствующего объекта не считается ошибкой (идемпотентно)")
    void deleteIsIdempotent() {
        LocalArtifactStorage storage = storage();

        org.junit.jupiter.api.Assertions.assertDoesNotThrow(
                () -> storage.delete("never-existed"));
    }

    @Test
    @DisplayName("Чтение отсутствующего объекта — ошибка, а не пустой поток")
    void openMissingThrows() {
        LocalArtifactStorage storage = storage();

        assertThrows(IOException.class, () -> storage.open("missing"));
        assertEquals(-1, storage.size("missing"));
    }
}
