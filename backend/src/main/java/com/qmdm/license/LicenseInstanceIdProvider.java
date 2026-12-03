package com.qmdm.license;

import com.qmdm.model.AppSetting;
import com.qmdm.repository.AppSettingRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Постоянный идентификатор установки (instance fingerprint), к которому привязывается лицензия.
 *
 * <p><b>Зачем.</b> Привязка делает лицензию непереносимой: файл, выданный для установки A,
 * не подойдёт для установки B ({@link LicenseOutcome#FINGERPRINT_MISMATCH}).
 *
 * <p><b>Где хранится.</b> Основное место — БД ({@code app_settings}, ключ {@code license.instance.id}),
 * дополнительно зеркало в файл ({@code qmdm.license.instance-file}). Дубль нужен потому, что
 * идентификатор должен пережить восстановление/перенос БД: если бы он жил только в БД, откат
 * базы «сменил» бы инстанс и действующая лицензия стала бы недействительной.
 *
 * <p>Значение генерируется один раз ({@code UUID}) и не секрет — его передают вендору для выпуска.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LicenseInstanceIdProvider {

    /** Ключ в {@code app_settings}. */
    public static final String KEY_INSTANCE_ID = "license.instance.id";

    private final AppSettingRepository repository;
    private final LicenseProperties properties;

    private volatile String cached;

    /** Идентификатор установки (создаётся при первом обращении). */
    @Transactional
    public synchronized String getInstanceId() {
        if (cached != null && !cached.isBlank()) {
            return cached;
        }
        // Приоритет — файл (переживает восстановление БД), затем БД, затем генерация.
        String fromFile = readFile();
        String fromDb = readDb();
        String id = firstNonBlank(fromFile, fromDb);
        if (id == null) {
            id = UUID.randomUUID().toString();
            log.info("Generated new QMDM instance id for license binding");
        }
        cached = id;
        // Синхронизируем оба хранилища (best-effort: файл может быть недоступен локально).
        if (!id.equals(fromDb)) {
            writeDb(id);
        }
        if (!id.equals(fromFile)) {
            writeFile(id);
        }
        return id;
    }

    private Optional<String> instanceFilePath() {
        String p = properties.getInstanceFile();
        if (p == null || p.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(p.trim());
    }

    private String readFile() {
        return instanceFilePath().map(p -> {
            try {
                Path path = Paths.get(p);
                if (Files.exists(path)) {
                    String value = Files.readString(path, StandardCharsets.UTF_8).trim();
                    return value.isBlank() ? null : value;
                }
            } catch (Exception e) {
                log.warn("Failed to read license instance file: {}", e.getMessage());
            }
            return null;
        }).orElse(null);
    }

    private void writeFile(String id) {
        instanceFilePath().ifPresent(p -> {
            try {
                Path path = Paths.get(p);
                Path parent = path.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.writeString(path, id, StandardCharsets.UTF_8);
            } catch (Exception e) {
                log.warn("Failed to persist license instance file: {}", e.getMessage());
            }
        });
    }

    private String readDb() {
        return repository.findById(KEY_INSTANCE_ID)
                .map(AppSetting::getValue)
                .filter(v -> v != null && !v.isBlank())
                .map(String::trim)
                .orElse(null);
    }

    private void writeDb(String id) {
        AppSetting setting = repository.findById(KEY_INSTANCE_ID).orElseGet(() -> {
            AppSetting created = new AppSetting();
            created.setKey(KEY_INSTANCE_ID);
            return created;
        });
        setting.setValue(id);
        setting.setDescription("Идентификатор установки QMDM для привязки лицензии (не секрет)");
        setting.setUpdatedAt(OffsetDateTime.now());
        repository.save(setting);
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) {
            return a;
        }
        return (b != null && !b.isBlank()) ? b : null;
    }
}
