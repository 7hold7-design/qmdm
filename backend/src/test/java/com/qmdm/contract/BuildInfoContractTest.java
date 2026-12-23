package com.qmdm.contract;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Contract Guard для {@code /actuator/info} (Спринт B, подэтап B5′.4).
 *
 * <p><b>Зачем.</b> Эндпоинт {@code /actuator/info} отвечает на вопрос «какой именно артефакт
 * запущен на контуре». Ответ строится из {@code META-INF/build-info.properties}, который
 * генерирует Gradle-задача {@code bootBuildInfo} (включается одной строкой
 * {@code springBoot { buildInfo() }} в {@code backend/build.gradle}) и упаковывает {@code bootJar}.
 *
 * <p>Если эту строку убрать, приложение продолжит работать — просто {@code /actuator/info}
 * молча останется пустым, и определить версию развёрнутого backend станет нечем. Такой откат
 * ловится <b>только здесь</b>: компиляция и остальные тесты его не замечают.
 *
 * <p><b>Как работает.</b> Читает ресурс из classpath напрямую (так же, как
 * {@code BuildInfoContributor}) — без Spring-контекста, БД и брокеров. Поэтому тест
 * выполняется в общем шаге {@code ./gradlew test} вместе с остальными «чистыми» тестами.
 *
 * <p><b>Ограничение (важно при разборе локального прогона).</b> Тест проверяет ресурс,
 * который уже попал в {@code build/}, поэтому после удаления {@code buildInfo()} в
 * <i>инкрементальной</i> сборке старый файл может остаться на месте и замаскировать откат.
 * В CI (чистый checkout, задача {@code bootBuildInfo} — часть графа {@code classes})
 * проверка всегда честная. Для локальной проверки чистого состояния — удалите каталог
 * {@code build/resources} перед прогоном.
 *
 * <p><b>Секреты.</b> В {@code build-info.properties} попадают только несекретные координаты
 * сборки (версия, артефакт, группа, время) — см. {@code 04-security-mdm.md} §7.
 *
 * <p>Состав тестов: (1) ресурс присутствует и содержит координаты; (2) версия совпадает
 * с {@code version} из {@code build.gradle}; (3) среди ключей нет секретоподобных имён;
 * (4) {@code application.yml} раскрывает <b>только</b> build-info
 * ({@code management.info.defaults.enabled: false}), не открывая {@code env}/{@code git}/
 * {@code java}/{@code os}/{@code process}.
 */
class BuildInfoContractTest {

    /** Ресурс, который читает {@code BuildInfoContributor} для ответа {@code /actuator/info}. */
    private static final String BUILD_INFO_RESOURCE = "META-INF/build-info.properties";

    private Properties loadBuildInfo() throws Exception {
        ClassPathResource resource = new ClassPathResource(BUILD_INFO_RESOURCE);
        assertTrue(resource.exists(),
                "Ресурс " + BUILD_INFO_RESOURCE + " отсутствует в classpath: сборка потеряла версию. "
                        + "Проверьте, что в backend/build.gradle остался блок `springBoot { buildInfo() }` "
                        + "(генерирует Gradle-задача bootBuildInfo) — иначе /actuator/info отдаёт пустой ответ.");

        Properties props = new Properties();
        try (InputStream in = resource.getInputStream()) {
            props.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return props;
    }

    @Test
    @DisplayName("build-info.properties присутствует и содержит несекретные координаты сборки")
    void buildInfoResourceIsPackaged() throws Exception {
        Properties props = loadBuildInfo();

        assertFalse(props.getProperty("build.version", "").isBlank(),
                "build.version пуст — /actuator/info не сможет назвать версию артефакта");
        assertEquals("qmdm-backend", props.getProperty("build.artifact"),
                "build.artifact должен совпадать с именем артефакта из build.gradle");
        assertEquals("com.qmdm", props.getProperty("build.group"),
                "build.group должен совпадать с group проекта");
    }

    @Test
    @DisplayName("Версия сборки — из version.properties (единый источник), не хардкод в properties")
    void buildVersionMatchesProjectVersion() throws Exception {
        Properties props = loadBuildInfo();

        // Версия — единый источник истины: version.properties в корне репозитория
        // (для docker-сборки — зеркало backend/version.properties). См. adr-028.
        // Тест фиксирует связь: смена версии продукта обязана отразиться в /actuator/info.
        String expected = expectedProductVersion();
        assertEquals(expected, props.getProperty("build.version"),
                "Версия в build-info.properties разошлась с version.properties");
    }

    /**
     * Ожидаемая версия продукта: системное свойство {@code qmdm.product.version}
     * (пробрасывается Gradle-задачей test из build.gradle) либо, при запуске вне Gradle
     * (IDE), — чтение корневого {@code ../version.properties} относительно рабочего каталога.
     */
    private String expectedProductVersion() throws Exception {
        String fromProp = System.getProperty("qmdm.product.version");
        if (fromProp != null && !fromProp.isBlank()) {
            return fromProp.trim();
        }
        java.nio.file.Path root = java.nio.file.Path.of(System.getProperty("user.dir"), "..", "version.properties")
                .normalize();
        assertTrue(java.nio.file.Files.exists(root),
                "Не найдено ни системное свойство qmdm.product.version, ни " + root);
        Properties p = new Properties();
        try (java.io.InputStream in = java.nio.file.Files.newInputStream(root)) {
            p.load(new java.io.InputStreamReader(in, StandardCharsets.UTF_8));
        }
        return p.getProperty("version").trim();
    }

    @Test
    @DisplayName("build-info.properties не содержит секретов (только координаты сборки)")
    void buildInfoContainsNoSecrets() throws Exception {
        Properties props = loadBuildInfo();

        // Защита от случайного расширения buildInfo { properties { } } чувствительными полями
        // (04-security-mdm.md §1.2, §7): имена ключей не должны содержать очевидно секретных слов.
        for (String key : props.stringPropertyNames()) {
            String lower = key.toLowerCase();
            assertFalse(lower.contains("secret") || lower.contains("password") || lower.contains("token"),
                    "Ключ build-info.properties содержит секретоподобное имя: " + key);
        }
    }

    @Test
    @DisplayName("/actuator/info раскрывает только build-info (env/git/java/os/process выключены)")
    void onlyBuildInfoIsExposed() throws Exception {
        Properties config = loadApplicationYml();

        // Ответ /actuator/info расширяет поверхность раскрытия информации, поэтому
        // набор contributor'ов фиксируется тестом (04-security-mdm.md §7, .clinerules §7.6).
        assertEquals("false", config.getProperty("management.info.defaults.enabled"),
                "Снятие management.info.defaults.enabled: false откроет env/git/java/os/process в /actuator/info");
        assertEquals("true", config.getProperty("management.info.build.enabled"),
                "management.info.build.enabled: true обязателен — иначе в ответе не будет версии сборки");
    }

    /** Читает плоские ключи {@code application.yml} (без подстановки переменных окружения). */
    private Properties loadApplicationYml() throws Exception {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader()
                .load("application", new ClassPathResource("application.yml"));
        assertFalse(sources.isEmpty(), "application.yml не прочитан — проверьте, что файл в ресурсах backend");

        Properties flat = new Properties();
        for (PropertySource<?> source : sources) {
            if (source instanceof EnumerablePropertySource<?> enumerable) {
                for (String name : enumerable.getPropertyNames()) {
                    flat.setProperty(name, String.valueOf(enumerable.getProperty(name)));
                }
            }
        }
        return flat;
    }
}
