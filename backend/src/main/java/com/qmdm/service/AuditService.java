package com.qmdm.service;

import com.qmdm.dto.audit.AuditLogDto;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.model.AuditLog;
import com.qmdm.repository.AuditLogRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Аудит действий администратора.
 *
 * <p>Запись выполняется в отдельной транзакции ({@link Propagation#REQUIRES_NEW}):
 * сбой аудита не должен откатывать и не должен ломать бизнес-операцию.
 * Ошибки аудита логируются, но не пробрасываются наружу.
 *
 * <p><b>Секреты не записываются</b> — ни пароли, ни токены, ни подписи
 * ({@code 04-security-mdm.md} §7).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditLogRepository auditLogRepository;
    /** Публикация события аудита для панели (видят только ADMIN). */
    private final DomainEventPublisher eventPublisher;

    /** Основные действия (свободные строки; для фильтра в UI). */
    public static final String ACTION_CREATE = "CREATE";
    public static final String ACTION_UPDATE = "UPDATE";
    public static final String ACTION_DELETE = "DELETE";
    public static final String ACTION_SEND_COMMAND = "SEND_COMMAND";
    public static final String ACTION_PUSH_SEND = "PUSH_SEND";
    public static final String ACTION_DEVICE_CONFIRM = "DEVICE_CONFIRM";
    /** Сброс пароля учётной записи панели (значение пароля в details НЕ пишется). */
    public static final String ACTION_PASSWORD_RESET = "PASSWORD_RESET";
    /** Загрузка файла/APK в хранилище панели (распространение кода на парк). */
    public static final String ACTION_UPLOAD = "UPLOAD";
    /** Выгрузка отчёта (данные парка — факт выгрузки обязан быть в журнале). */
    public static final String ACTION_EXPORT = "EXPORT";

    /**
     * Рассылка сообщения на устройства (Этап 1).
     *
     * <p><b>Почему отдельное действие.</b> Сообщение видят все пользователи устройств, и оно
     * выглядит как системное уведомление MDM: администратор должен иметь возможность ответить
     * на вопрос «кто и когда что-то показывал парку», не разбирая журнал команд. Текст сообщения
     * в {@code details} <b>не пишется</b> — только длина ({@code 04-security-mdm.md} §7).
     */
    public static final String ACTION_MESSAGE_SEND = "MESSAGE_SEND";

    /**
     * Сессия удалённого управления (G10): запрос, старт, остановка, закрытие.
     *
     * <p><b>Почему отдельное действие, а не {@code SEND_COMMAND}.</b> Наблюдение за экраном
     * рабочего места — самостоятельный факт доступа к приватным данным: администратор должен
     * иметь возможность ответить на вопрос «кто и когда смотрел экран этого устройства»,
     * не выискивая среди команд. Кадры и введённый текст в аудит не пишутся никогда.
     */
    public static final String ACTION_REMOTE_SESSION = "REMOTE_SESSION";

    /**
     * Режим «Потеряно» (анти-кража, V66): включение/снятие.
     *
     * <p><b>Почему отдельное действие.</b> Включение режима блокирует устройство и запускает
     * слежение — администратор должен видеть, «кто и когда объявил это устройство утерянным».
     * Текст сообщения и контакты в {@code details} <b>не пишутся</b> — только факты
     * ({@code enabled}, {@code hasPhone}, {@code hasEmail}) ({@code 04-security-mdm.md} §1.2, §7).
     */
    public static final String ACTION_LOST_MODE = "LOST_MODE";

    /** Типы сущностей. */
    public static final String ENTITY_DEVICE = "DEVICE";
    public static final String ENTITY_CONFIGURATION = "CONFIGURATION";
    public static final String ENTITY_GROUP = "GROUP";
    public static final String ENTITY_APPLICATION = "APPLICATION";
    public static final String ENTITY_COMMAND = "COMMAND";
    public static final String ENTITY_PUSH = "PUSH";
    /** Учётная запись панели администратора. */
    public static final String ENTITY_USER = "USER";
    /** Несекретная настройка панели (раздел «Настройки»). */
    public static final String ENTITY_SETTING = "SETTING";
    /** Файл в хранилище панели (APK/вложение). */
    public static final String ENTITY_FILE = "FILE";

    /** Оповещение MDM (геозона) — событие безопасности, удаление фиксируется в аудите. */
    public static final String ENTITY_ALERT = "ALERT";

    /** Тип сущности «сообщение» (рассылка администратора, Этап 1). */
    public static final String ENTITY_MESSAGE = "MESSAGE";

    /** Геозона (правило geo-fencing) — изменение правила слежения фиксируется в аудите. */
    public static final String ENTITY_GEOFENCE = "GEOFENCE";

    /** Версия приложения (APK), распространяемая на устройства. */
    public static final String ENTITY_APPLICATION_VERSION = "APPLICATION_VERSION";
    /** Удалённые логи устройств (очистка телеметрии). */
    public static final String ENTITY_DEVICE_LOG = "DEVICE_LOG";
    /** Выгрузка отчёта (CSV). */
    public static final String ENTITY_REPORT = "REPORT";

    /**
     * Лицензия продукта (офлайн-модель). Факт перечитывания/смены лицензии фиксируется
     * ({@code 04-security-mdm.md} §7): лицензия определяет права всего контура, и «когда
     * и какая лицензия была установлена» должно быть восстановимо. Секретов в details нет —
     * только состояние, заказчик и идентификатор лицензии.
     */
    public static final String ENTITY_LICENSE = "LICENSE";

    /**
     * Артефакт удалённой поддержки (снимок экрана / файл с устройства).
     * Просмотр экрана рабочего места — чувствительная операция, поэтому и запрос,
     * и получение, и скачивание, и удаление попадают в журнал.
     */
    public static final String ENTITY_ARTIFACT = "ARTIFACT";

    /**
     * Публичный CA-сертификат (G9). Подмена корневого CA позволяет подменить трафик
     * устройств парка, поэтому состав доверенных сертификатов фиксируется в журнале.
     */
    public static final String ENTITY_CERTIFICATE = "CERTIFICATE";

    /**
     * Профиль устройства (SOTI-подобная модель): набор настроек, назначенный на группу или на
     * устройство. Одно изменение профиля меняет поведение сразу многих устройств, поэтому
     * создание/изменение/удаление и назначения фиксируются в журнале (без значений полей —
     * только имя, число переопределений и цель).
     */
    public static final String ENTITY_PROFILE = "PROFILE";

    /**
     * Пакет приложений (Application Bundles): именованный набор приложений каталога,
     * применяемый к конфигурациям. Создание/изменение/удаление/применение фиксируются
     * в журнале (в {@code details} — имя и счётчики, без состава).
     */
    public static final String ENTITY_BUNDLE = "BUNDLE";

    /**
     * Отдельное действие для запроса удалённой поддержки: команда как таковая
     * фиксируется {@code SEND_COMMAND}, но факт «администратор посмотрел экран
     * устройства» должен читаться в журнале однозначно.
     */
    public static final String ACTION_REMOTE_SUPPORT = "REMOTE_SUPPORT";

    /**
     * Действие, применённое геозоной при пересечении границы (G5).
     *
     * <p><b>Почему отдельное действие, а не {@code SEND_COMMAND}.</b> Действие инициировано
     * не человеком, а сработавшей политикой зоны. Администратор должен видеть «это сделала
     * геозона такая-то», а не искать источник среди команд. В {@code details} — deviceId,
     * trigger, actionType, result (без секретов).
     */
    public static final String ACTION_GEOFENCE_ACTION = "GEOFENCE_ACTION";

    /**
     * Продление сессии панели по refresh-токену (успешное) — событие доступа к панели,
     * фиксируется без значений токенов ({@code 04-security-mdm.md} §7).
     */
    public static final String ACTION_AUTH_REFRESH = "AUTH_REFRESH";

    /** Выход из панели (отзыв refresh-токена). */
    public static final String ACTION_AUTH_LOGOUT = "AUTH_LOGOUT";

    /**
     * Инцидент безопасности: предъявлен уже использованный (отозванный) refresh-токен.
     * С высокой вероятностью токен украден — вся цепочка отозвана. Должно быть в журнале.
     */
    public static final String ACTION_AUTH_TOKEN_REUSE = "AUTH_TOKEN_REUSE";

    /** Второй фактор панели: успешная проверка кода при входе (коды в детали не пишутся). */
    public static final String ACTION_AUTH_TOTP_OK = "AUTH_TOTP_OK";

    /** Второй фактор панели: код отклонён (причина не раскрывается — не помогает подбору). */
    public static final String ACTION_AUTH_TOTP_FAILED = "AUTH_TOTP_FAILED";

    /** Второй фактор панели: выдан секрет/подтверждена привязка или выполнена перепривязка. */
    public static final String ACTION_AUTH_TOTP_SETUP = "AUTH_TOTP_SETUP";

    /** Второй фактор панели: отключён пользователем (пароль + код). Для ADMIN запрещено. */
    public static final String ACTION_AUTH_TOTP_DISABLED = "AUTH_TOTP_DISABLED";

    /** Второй фактор панели: предъявлен одноразовый код восстановления (он израсходован). */
    public static final String ACTION_AUTH_TOTP_RECOVERY_USED = "AUTH_TOTP_RECOVERY_USED";

    /** Второй фактор панели: сброшен другим администратором (утеря телефона) — с аудитом. */
    public static final String ACTION_AUTH_TOTP_RESET = "AUTH_TOTP_RESET";


    /**
     * Записывает действие в журнал аудита.
     *
     * @param action     действие ({@code CREATE}/{@code UPDATE}/...)
     * @param entityType тип сущности
     * @param entityId   идентификатор сущности (может быть {@code null})
     * @param details    дополнительный контекст (БЕЗ секретов), может быть {@code null}
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String action, String entityType, String entityId, Map<String, Object> details) {
        try {
            AuditLog entry = new AuditLog();
            entry.setAction(action);
            entry.setEntityType(entityType);
            entry.setEntityId(entityId);
            entry.setDetails(details);
            entry.setIpAddress(currentIp());

            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.isAuthenticated()
                    && !"anonymousUser".equals(auth.getPrincipal())) {
                entry.setUsername(auth.getName());
                if (auth.getPrincipal() instanceof com.qmdm.model.User u) {
                    entry.setUserId(u.getId());
                }
            }

            auditLogRepository.save(entry);
            // Журнал аудита в открытой странице /admin/audit обновляется мгновенно.
            eventPublisher.auditCreated(entityType, entityId);
        } catch (Exception ex) {
            // Аудит не должен ронять основную операцию.
            log.warn("Failed to write audit entry action={} entity={}/{}: {}",
                     action, entityType, entityId, ex.getMessage());
        }
    }

    private String currentIp() {
        try {
            var attrs = RequestContextHolder.getRequestAttributes();
            if (attrs instanceof ServletRequestAttributes sra) {
                HttpServletRequest req = sra.getRequest();
                String xff = req.getHeader("X-Forwarded-For");
                if (xff != null && !xff.isBlank()) {
                    int comma = xff.indexOf(',');
                    return (comma > 0 ? xff.substring(0, comma) : xff).trim();
                }
                return req.getRemoteAddr();
            }
        } catch (Exception ignored) {
            // Вне HTTP-контекста (job/worker) IP отсутствует.
        }
        return null;
    }

    // ================= Панель =================

    @Transactional(readOnly = true)
    public Page<AuditLogDto> search(String username, String action, String entityType,
                                    String entityId, LocalDateTime from, LocalDateTime to,
                                    int page, int size) {
        Specification<AuditLog> spec = buildSpec(username, action, entityType, entityId, from, to);
        Pageable pageable = PageRequest.of(Math.max(page, 0),
                Math.min(Math.max(size, 1), 500),
                Sort.by(Sort.Direction.DESC, "createdAt"));
        return auditLogRepository.findAll(spec, pageable).map(AuditLogDto::fromEntity);
    }

    /** Экспорт для отчёта: без постраничности, с жёстким верхним лимитом. */
    @Transactional(readOnly = true)
    public List<AuditLogDto> export(LocalDateTime from, LocalDateTime to, int limit) {
        Specification<AuditLog> spec = buildSpec(null, null, null, null, from, to);
        int capped = Math.min(Math.max(limit, 1), 10000);
        Pageable pageable = PageRequest.of(0, capped, Sort.by(Sort.Direction.DESC, "createdAt"));
        return auditLogRepository.findAll(spec, pageable).getContent()
                .stream().map(AuditLogDto::fromEntity).collect(Collectors.toList());
    }

    private Specification<AuditLog> buildSpec(String username, String action, String entityType,
                                              String entityId, LocalDateTime from, LocalDateTime to) {
        return (root, query, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            if (username != null && !username.isBlank())
                ps.add(cb.equal(root.get("username"), username));
            if (action != null && !action.isBlank())
                ps.add(cb.equal(root.get("action"), action));
            if (entityType != null && !entityType.isBlank())
                ps.add(cb.equal(root.get("entityType"), entityType));
            if (entityId != null && !entityId.isBlank())
                ps.add(cb.equal(root.get("entityId"), entityId));
            if (from != null) ps.add(cb.greaterThanOrEqualTo(root.<OffsetDateTime>get("createdAt"),
                    from.atZone(ZoneOffset.UTC).toOffsetDateTime()));
            if (to != null) ps.add(cb.lessThanOrEqualTo(root.<OffsetDateTime>get("createdAt"),
                    to.atZone(ZoneOffset.UTC).toOffsetDateTime()));
            return ps.isEmpty() ? cb.conjunction() : cb.and(ps.toArray(new Predicate[0]));
        };
    }
}
