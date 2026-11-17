package com.qmdm.contract;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.annotation.MergedAnnotation;
import org.springframework.core.annotation.MergedAnnotations;
import org.springframework.core.annotation.MergedAnnotations.SearchStrategy;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Contract Guard — защита публичного API от незаметного «ломающего» изменения
 * (Спринт B, подэтап B5′).
 *
 * <p><b>Зачем.</b> Android-клиенты на устройствах обновляются не одновременно с сервером,
 * а панель — отдельный артефакт. Удаление эндпоинта, переименование {@code @PathVariable}
 * или смена возвращаемого типа ломает потребителя, но при этом прекрасно проходит
 * компиляцию и существующие тесты (они проверяют логику, а не форму контракта).
 * Этот тест фиксирует <i>форму</i> API в файле {@code backend/api/api-surface.txt}
 * и падает при любом расхождении — правка контракта становится <u>видимой в ревью</u>.
 *
 * <p><b>Как работает.</b> Сканирует {@code classpath*:com/qmdm/controller/**}, вытаскивает
 * через рефлексию аннотации Spring MVC ({@code @GetMapping}, {@code @PostMapping}, …,
 * {@code @PathVariable}/{@code @RequestParam}/{@code @RequestHeader}, {@code @PreAuthorize})
 * и строит канонический отсортированный снимок. Spring-контекст, БД и брокеры
 * <b>не нужны</b> — тест остаётся «чистым» и выполняется в общем шаге {@code ./gradlew test}
 * (см. {@code .github/workflows/ci.yml}: секреты в CI не задаются).
 *
 * <p><b>Как менять контракт осознанно.</b> Сначала — запись в
 * {@code .clinerules/03-api-contracts.md} (источник истины), затем перегенерация снимка:
 * <pre>
 *   .\gradlew.bat test --tests com.qmdm.contract.ApiSurfaceSnapshotTest -Dapi.snapshot.update=true
 * </pre>
 * Изменение файла {@code api-surface.txt} попадает в дифф ревью — это и есть контроль.
 *
 * <p><b>Что НЕ проверяется:</b> поля DTO (их состав — предмет {@code 03-api-contracts.md}
 * и ревью), а также правила {@code SecurityConfig} (у них свой смысл: путь может быть
 * защищён фильтром, а не маппингом). Снимок отвечает ровно за форму маршрутов.
 */
class ApiSurfaceSnapshotTest {

    /** Каталог контроллеров (все REST-контракты backend живут здесь). */
    private static final String CONTROLLER_PATTERN = "classpath*:com/qmdm/controller/**/*.class";

    /** Снимок контракта: относительный путь от корня модуля {@code backend}. */
    private static final String SNAPSHOT_RELATIVE_PATH = "api/api-surface.txt";

    /** Системное свойство осознанной перегенерации снимка. */
    private static final String UPDATE_PROPERTY = "api.snapshot.update";

    @Test
    @DisplayName("Форма REST API совпадает со снимком (нет незаметного ломающего изменения)")
    void apiSurfaceMatchesSnapshot() throws Exception {
        List<String> actual = collectApiSurface();
        assertTrue(actual.size() > 20,
                "Снимок контракта подозрительно мал (" + actual.size() + " записей) — "
                        + "вероятно, контроллеры не найдены: проверьте " + CONTROLLER_PATTERN);

        Path snapshot = resolveProjectDir().resolve(SNAPSHOT_RELATIVE_PATH);

        if (Boolean.parseBoolean(System.getProperty(UPDATE_PROPERTY, "false"))) {
            writeSnapshot(snapshot, actual);
            return;
        }

        if (!Files.exists(snapshot)) {
            fail("Снимок контракта отсутствует: " + snapshot + System.lineSeparator()
                    + "Сгенерируйте его: .\\gradlew.bat test --tests "
                    + ApiSurfaceSnapshotTest.class.getName() + " -D" + UPDATE_PROPERTY + "=true");
        }

        List<String> expected = readSnapshot(snapshot);
        if (!expected.equals(actual)) {
            fail(buildDiffMessage(snapshot, expected, actual));
        }
    }

    // ================= Сбор формы API =================

    /**
     * Канонический список маршрутов: {@code <МЕТОД> <путь> [<параметры>] -> <тип> [<права>]}.
     * Отсортирован — порядок объявления методов в классах не влияет на снимок.
     */
    private List<String> collectApiSurface() throws Exception {
        Set<String> entries = new TreeSet<>();
        for (Class<?> controller : loadControllerClasses()) {
            collectFromClass(controller, entries);
        }
        return new ArrayList<>(entries);
    }

    /** Загружает классы контроллеров из classpath (без Spring-контекста). */
    private Set<Class<?>> loadControllerClasses() throws Exception {
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        Resource[] resources = resolver.getResources(CONTROLLER_PATTERN);

        Set<Class<?>> classes = new LinkedHashSet<>();
        for (Resource resource : resources) {
            String uri = resource.getURI().toString();
            // Пропускаем вложенные/анонимные классы (Foo$Bar.class) — контрактов не задают.
            if (uri.contains("$")) continue;

            String className = toClassName(uri);
            if (className == null) continue;

            try {
                classes.add(Class.forName(className, false, getClass().getClassLoader()));
            } catch (Throwable ex) {
                fail("Не удалось загрузить класс контроллера " + className
                        + " для снимка контракта: " + ex);
            }
        }
        return classes;
    }

    /** {@code file:/.../com/qmdm/controller/X.class} → {@code com.qmdm.controller.X}. */
    private String toClassName(String uri) {
        int index = uri.indexOf("com/qmdm/controller/");
        if (index < 0) return null;
        String relative = uri.substring(index + "com/qmdm/controller/".length());
        if (!relative.endsWith(".class")) return null;
        return "com.qmdm.controller." + relative.substring(0, relative.length() - ".class".length())
                .replace('/', '.');
    }

    /** Добавляет в снимок все маршруты одного контроллера. */
    private void collectFromClass(Class<?> controller, Set<String> entries) {
        MergedAnnotations classAnnotations =
                MergedAnnotations.from(controller, SearchStrategy.TYPE_HIERARCHY);
        MergedAnnotation<RequestMapping> classMapping = classAnnotations.get(RequestMapping.class);

        String[] basePaths = classMapping.isPresent() ? pathsOf(classMapping) : new String[]{""};
        String classAuthority = authorityOf(classAnnotations);
        boolean isRestController = AnnotatedElementUtils.hasAnnotation(controller, RestController.class);

        for (Method method : controller.getDeclaredMethods()) {
            MergedAnnotations methodAnnotations =
                    MergedAnnotations.from(method, SearchStrategy.TYPE_HIERARCHY);
            MergedAnnotation<RequestMapping> mapping = methodAnnotations.get(RequestMapping.class);
            if (!mapping.isPresent()) continue;

            String httpMethods = httpMethodsOf(mapping);
            String authority = authorityOf(methodAnnotations);
            if ("public".equals(authority)) authority = classAuthority;

            String returnType = shorten(method.getGenericReturnType().getTypeName());
            String params = parametersOf(method);

            for (String basePath : basePaths) {
                for (String methodPath : pathsOf(mapping)) {
                    String path = normalizePath(basePath + "/" + methodPath);
                    entries.add(httpMethods + " " + path + params + " -> " + returnType
                            + " [" + authority + "]");
                }
            }
        }

        if (!isRestController && classMapping.isPresent()) {
            // Класс объявляет маршрут, но не помечен @RestController — фиксируем факт:
            // снятие аннотации делает контракт недействительным и должно быть видно в диффе.
            entries.add("!NOT_REST_CONTROLLER " + controller.getName());
        }
    }

    // ================= Аннотации Spring MVC =================

    private String[] pathsOf(MergedAnnotation<RequestMapping> mapping) {
        RequestMapping merged = mapping.synthesize();
        String[] paths = merged.path();
        if (paths.length == 0) paths = merged.value();
        if (paths.length == 0) return new String[]{""};
        return paths;
    }

    private String httpMethodsOf(MergedAnnotation<RequestMapping> mapping) {
        RequestMethod[] methods = mapping.synthesize().method();
        if (methods.length == 0) return "ANY";
        StringBuilder sb = new StringBuilder();
        for (RequestMethod m : methods) {
            if (sb.length() > 0) sb.append(',');
            sb.append(m.name());
        }
        return sb.toString();
    }

    private String authorityOf(MergedAnnotations annotations) {
        MergedAnnotation<PreAuthorize> preAuthorize = annotations.get(PreAuthorize.class);
        if (!preAuthorize.isPresent()) return "public";
        String value = preAuthorize.synthesize().value();
        if (value == null || value.isBlank()) return "public";
        return value.replaceAll("\\s+", " ").trim();
    }

    /** Компактное описание параметров: {@code [path:number,query:page,header:X-Signature]}. */
    private String parametersOf(Method method) {
        Set<String> params = new TreeSet<>();
        for (Parameter parameter : method.getParameters()) {
            PathVariable pathVariable =
                    AnnotatedElementUtils.findMergedAnnotation(parameter, PathVariable.class);
            if (pathVariable != null) {
                params.add("path:" + annotationName(pathVariable.value(), pathVariable.name(),
                        parameter.getName()));
                continue;
            }
            RequestParam requestParam =
                    AnnotatedElementUtils.findMergedAnnotation(parameter, RequestParam.class);
            if (requestParam != null) {
                params.add("query:" + annotationName(requestParam.value(), requestParam.name(),
                        parameter.getName()));
                continue;
            }
            RequestHeader requestHeader =
                    AnnotatedElementUtils.findMergedAnnotation(parameter, RequestHeader.class);
            if (requestHeader != null) {
                params.add("header:" + annotationName(requestHeader.value(), requestHeader.name(),
                        parameter.getName()));
                continue;
            }
            if (AnnotatedElementUtils.findMergedAnnotation(parameter, RequestBody.class) != null) {
                params.add("body:" + shorten(parameter.getParameterizedType().getTypeName()));
            }
        }
        return params.isEmpty() ? "" : " [" + String.join(",", params) + "]";
    }

    private String annotationName(String value, String name, String javaName) {
        if (value != null && !value.isBlank()) return value;
        if (name != null && !name.isBlank()) return name;
        return javaName;
    }

    /** {@code /api//devices/} → {@code /api/devices}; пустой путь метода не даёт дубля слэша. */
    private String normalizePath(String raw) {
        String path = raw.replaceAll("/{2,}", "/");
        if (path.length() > 1 && path.endsWith("/")) path = path.substring(0, path.length() - 1);
        return path;
    }

    /** Укорачивает имена пакетов, чтобы дифф снимка читался человеком. */
    private String shorten(String typeName) {
        return typeName
                .replace("org.springframework.http.", "")
                .replace("org.springframework.data.domain.", "")
                .replace("org.springframework.web.server.", "")
                .replace("com.qmdm.dto.", "")
                .replace("com.qmdm.", "")
                .replace("java.util.", "")
                .replace("java.lang.", "")
                .replace("java.time.", "");
    }

    // ================= Работа со снимком =================

    /** Корень модуля backend: ближайший каталог вверх, содержащий точку входа приложения. */
    private Path resolveProjectDir() {
        Path dir = Paths.get("").toAbsolutePath();
        for (int i = 0; i < 5 && dir != null; i++) {
            if (Files.exists(dir.resolve("src/main/java/com/qmdm/QmdmApplication.java"))) {
                return dir;
            }
            dir = dir.getParent();
        }
        return fail("Не удалось определить корень модуля backend (искали "
                + "src/main/java/com/qmdm/QmdmApplication.java от "
                + Paths.get("").toAbsolutePath() + ")");
    }

    /** Читает снимок, игнорируя комментарии и пустые строки (устойчиво к BOM). */
    private List<String> readSnapshot(Path snapshot) throws Exception {
        List<String> lines = new ArrayList<>();
        for (String line : Files.readAllLines(snapshot, StandardCharsets.UTF_8)) {
            // BOM (\uFEFF) может появиться при правке файла в Windows-редакторе:
            // без снятия первая строка не распознаётся как комментарий и даёт ложное расхождение.
            String trimmed = line.replace("\uFEFF", "").strip();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
            lines.add(trimmed);
        }
        return lines;
    }

    /** Перезаписывает снимок (только при {@code -Dapi.snapshot.update=true}). */
    private void writeSnapshot(Path snapshot, List<String> entries) throws Exception {
        Files.createDirectories(snapshot.getParent());
        StringBuilder sb = new StringBuilder();
        sb.append("# QMDM API surface — СНИМОК КОНТРАКТА (Contract Guard, Спринт B / B5′).\n");
        sb.append("#\n");
        sb.append("# Файл ГЕНЕРИРУЕТСЯ автоматически — правьте не его, а .clinerules/03-api-contracts.md,\n");
        sb.append("# затем перегенерируйте снимок и приложите дифф к ревью:\n");
        sb.append("#   .\\gradlew.bat test --tests com.qmdm.contract.ApiSurfaceSnapshotTest -Dapi.snapshot.update=true\n");
        sb.append("#\n");
        sb.append("# Формат: <HTTP-метод> <путь> [<параметры>] -> <возвращаемый тип> [<@PreAuthorize>]\n");
        sb.append("# Проверяющий тест: com.qmdm.contract.ApiSurfaceSnapshotTest\n");
        sb.append("#\n");
        for (String entry : entries) {
            sb.append(entry).append('\n');
        }
        Files.writeString(snapshot, sb.toString(), StandardCharsets.UTF_8);
    }

    /** Человекочитаемое сообщение о расхождении: что добавилось, что удалилось/изменилось. */
    private String buildDiffMessage(Path snapshot, List<String> expected, List<String> actual) {
        Set<String> added = new TreeSet<>(actual);
        added.removeAll(expected);
        Set<String> removed = new TreeSet<>(expected);
        removed.removeAll(actual);

        StringBuilder sb = new StringBuilder();
        sb.append("ФОРМА REST API ИЗМЕНИЛАСЬ — снимок контракта не совпадает: ").append(snapshot);
        sb.append(System.lineSeparator()).append(System.lineSeparator());
        sb.append("Это НЕ обязательно ошибка, но изменение обязано быть осознанным:")
                .append(System.lineSeparator());
        sb.append("  1) опишите изменение в .clinerules/03-api-contracts.md (источник истины);")
                .append(System.lineSeparator());
        sb.append("  2) проверьте обратную совместимость (удалять/переименовывать нельзя без нового пути);")
                .append(System.lineSeparator());
        sb.append("  3) перегенерируйте снимок и приложите дифф к ревью:")
                .append(System.lineSeparator());
        sb.append("     .\\gradlew.bat test --tests ").append(ApiSurfaceSnapshotTest.class.getName())
                .append(" -D").append(UPDATE_PROPERTY).append("=true")
                .append(System.lineSeparator()).append(System.lineSeparator());

        if (!added.isEmpty()) {
            sb.append("ДОБАВЛЕНО (").append(added.size()).append("):").append(System.lineSeparator());
            added.forEach(e -> sb.append("  + ").append(e).append(System.lineSeparator()));
        }
        if (!removed.isEmpty()) {
            sb.append("УДАЛЕНО ИЛИ ИЗМЕНЕНО (").append(removed.size()).append("):")
                    .append(System.lineSeparator());
            removed.forEach(e -> sb.append("  - ").append(e).append(System.lineSeparator()));
        }
        return sb.toString();
    }
}



