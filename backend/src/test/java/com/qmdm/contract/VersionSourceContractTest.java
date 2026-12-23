package com.qmdm.contract;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Contract Guard единого источника версии продукта (ADR-028).
 *
 * <p><b>Зачем.</b> Версия продукта — SemVer из {@code version.properties} в корне репозитория.
 * Docker-сборки backend и frontend используют собственный build-context ({@code ./backend},
 * {@code ./frontend}), поэтому корневой файл в контекст не попадает — там читается
 * <b>зеркало</b> внутри каталога проекта. Зеркало легко забыть обновить при бампе, и тогда
 * docker-образ получит версию, отличную от исходников. Тест ловит такое расхождение.
 *
 * <p><b>Как работает.</b> Сравнивает {@code backend/version.properties} (зеркало) с корневым
 * {@code ../version.properties}. В CI и при локальном прогоне корень есть → проверка честная;
 * в docker-сборке корня нет — тест не падает (сверять не с чем). Значения версии обязаны
 * иметь формат {@code MAJOR.MINOR.PATCH}.
 *
 * <p>Секретов нет — только номер версии.
 */
class VersionSourceContractTest {

    @Test
    @DisplayName("Зеркало backend/version.properties совпадает с корневым version.properties")
    void mirrorMatchesRoot() throws Exception {
        Path projectDir = Path.of(System.getProperty("user.dir"));
        Path mirror = projectDir.resolve("version.properties");
        Path root = projectDir.resolve("..").resolve("version.properties").normalize();

        assertTrue(Files.exists(mirror),
                "Зеркало backend/version.properties отсутствует: " + mirror
                        + " (обновите через tools/bump-version.ps1)");

        if (!Files.exists(root)) {
            // Docker-сборка (context=./backend): корня нет, сверять не с чем.
            return;
        }

        assertEquals(readVersion(root), readVersion(mirror),
                "backend/version.properties разошлось с корневым version.properties — "
                        + "выполните tools/bump-version.ps1");
    }

    /** Читает и валидирует {@code version} из properties-файла (SemVer MAJOR.MINOR.PATCH). */
    private String readVersion(Path file) throws Exception {
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            p.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        String v = p.getProperty("version");
        assertTrue(v != null && v.matches("\\d+\\.\\d+\\.\\d+"),
                "Некорректная version в " + file + ": '" + v + "' (ожидается MAJOR.MINOR.PATCH)");
        return v.trim();
    }
}
