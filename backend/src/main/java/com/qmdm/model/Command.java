package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.Map;

@Entity
@Table(name = "commands")
@Data
@NoArgsConstructor
public class Command {
    
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;
    
    @Column(nullable = false)
    private String deviceId;
    
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private CommandType type;
    
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> parameters;
    
    @Enumerated(EnumType.STRING)
    private CommandStatus status = CommandStatus.PENDING;
    
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> result;
    
    @Column(name = "error_message")
    private String errorMessage;
    
    @Column(name = "sent_at")
    private LocalDateTime sentAt;
    
    @Column(name = "completed_at")
    private LocalDateTime completedAt;
    
    @Column(name = "expires_at")
    private LocalDateTime expiresAt;
    
    @Column(name = "retry_count")
    private Integer retryCount = 0;

    /**
     * Рассылка сообщения ({@code messages.id}) для команд {@code SHOW_MESSAGE}; {@code null} —
     * команда создана не рассылкой.
     *
     * <p><b>Зачем отдельная колонка, а не разбор JSONB.</b> Агрегаты («доставлено/прочитано») и
     * отмена недоставленных должны ходить в БД обычным JPQL: запрос по {@code parameters->>'messageId'}
     * был бы native-SQL, а его ошибки (тип-инференс параметров) видны только на боевом Postgres.
     * Колонка + индекс решают это без риска (V56).
     */
    @Column(name = "message_id", length = 36)
    private String messageId;
    
    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;
    
    public enum CommandType {
        INSTALL_APP, UNINSTALL_APP, UPDATE_APP,
        LOCK_DEVICE, UNLOCK_DEVICE, WIPE_DEVICE, REBOOT,
        UPDATE_CONFIGURATION, GET_DEVICE_INFO,
        CLEAR_APP_DATA, ENABLE_KIOSK_MODE, DISABLE_KIOSK_MODE,
        /**
         * Сброс пароля (PIN/графического ключа) экрана блокировки.
         *
         * <p>Пароль не передаётся: устройство снимает его через reset-token
         * ({@code DevicePolicyManager.resetPasswordWithToken(…, null, …)}). Поэтому
         * секретов в БД ({@code commands.parameters}) и push-payload не хранится.
         * Выполняется в Direct Boot (locked-режиме), CE-хранилище не требуется.
         */
        RESET_PASSWORD,

        // ==================== Удалённая поддержка (B3.2) ====================
        //
        // Эти команды не меняют состояние устройства, а «возвращают информацию»: снимок
        // экрана или файл. Путь обратно — не push, а артефакт (declare → upload): контур
        // устройств подписывает тело как UTF-8-строку, и бинарный файл через подпись не
        // пройдёт. В parameters передаётся {@code artifactId} — по нему устройство заявляет
        // выгрузку, и сервер понимает, какому запросу она отвечает.

        /**
         * Снимок экрана. Только Android 11 (API 30) и выше — там доступен
         * {@code AccessibilityService.takeScreenshot()}, который не требует диалога
         * согласия (в отличие от MediaProjection) и потому пригоден для киоска.
         */
        REQUEST_SCREENSHOT,

        /** Список файлов каталога (ответ — снимок каталога, {@code DeviceFileListing}). */
        LIST_FILES,

        /** Выгрузка одного файла с устройства (только из белого списка каталогов). */
        PULL_FILE,

        /**
         * Сканирование установленных приложений (инвентарь приложений, V41).
         *
         * <p>Устройство перечисляет пакеты через {@code PackageManager} и присылает снимок
         * на {@code PUT /rest/plugins/deviceapps/list/{number}} (таблица {@code device_apps}).
         * Артефакт не создаётся: ответ — не файл, а структурированный список. Администратор
         * затем выбирает приложения и импортирует их в конфигурацию.
         */
        SCAN_APPS,

        // ==================== Удалённое управление (G10) ====================
        //
        // Интерактивная сессия: администратор видит экран «живьём» и управляет им.
        // Отличие от B3 принципиальное: там «запрос → один результат (артефакт)», здесь —
        // живое двустороннее соединение. Устройство поднимает foreground-сервис с видимым
        // уведомлением-индикатором (см. .clinerules/01-android-client.md §1.1.3).
        //
        // Разбор решений (почему WebSocket, а не WebRTC/Janus; почему takeScreenshot, а не
        // MediaProjection) — memory-bank/adr-004-remote-control-transport.md.

        /**
         * Начать сессию удалённого управления. Устройство поднимает foreground-сервис,
         * подтверждает готовность ({@code POST /rest/remote/claim/{number}}) и получает
         * одноразовый токен для соединения.
         *
         * <p>В {@code parameters} сервер передаёт только {@code sessionId} — сам токен
         * устройство получает отдельным вызовом, уже по HMAC-подписи.
         */
        START_REMOTE_CONTROL,

        /**
         * Немедленно остановить сессию удалённого управления.
         *
         * <p>Отдельная команда, а не «устройство само догадается»: администратор должен
         * иметь возможность прекратить наблюдение <b>сейчас</b>, не дожидаясь TTL.
         * Устройство обязано снять уведомление-индикатор — иначе пункт «сессия видима»
         * перестал бы выполняться.
         */
        STOP_REMOTE_CONTROL,

        // ==================== Сообщения администратора (Этап 1) ====================
        //
        // Текст сообщения показывается пользователю устройства. Доезжать должно и до офлайн-устройств,
        // поэтому статус меняется не по факту публикации в MQTT, а по подтверждению устройства:
        // PENDING → (забрал опрос) SENT → (показано) DELIVERED → (Ознакомлен) COMPLETED.
        // Разбор решений — memory-bank/adr-026-message-delivery.md.

        /**
         * Показать пользователю сообщение администратора.
         *
         * <p>В {@code parameters}: {@code messageId} (один на всю рассылку — по нему клиент
         * отсекает повторную доставку), {@code from}, {@code title}, {@code text},
         * {@code severity}, {@code requireAck}. Текст — недоверенный ввод: клиент показывает его
         * как обычный текст, в логи не пишет.
         */
        SHOW_MESSAGE,

        // ================= Режим «Потеряно» (анти-кража, V66) =================
        //
        // SILENT-команды для поиска украденного устройства. Идут по той же инфраструктуре, что
        // REBOOT/WIPE (generic-очередь, push-маппинг, TTL, аудит). Разбор -- adr-035-lost-mode.md.

        /**
         * Воспроизвести сирену на максимальной громкости (поиск устройства рядом).
         *
         * <p>В {@code parameters} может быть {@code durationSec} (длительность, дефолт 60 с).
         * Останавливается командой {@link #STOP_SIREN} или снятием режима «Потеряно».
         */
        PLAY_SIREN,

        /** Остановить сирену ({@link #PLAY_SIREN}). */
        STOP_SIREN,

        /**
         * Снять режим «Потеряно». Транслируется клиенту как push {@code lostModeChanged}:
         * устройство перечитывает конфигурацию, в которой {@code lostMode} уже выключен, и
         * закрывает экран потери. Само снятие состояния — через сервис (не командой из панели),
         * команда оставлена для геозон/сценариев.
         */
        CLEAR_LOST_MODE
    }
    
    public enum CommandStatus {
        PENDING, SENT, DELIVERED, COMPLETED, FAILED, EXPIRED
    }
}
