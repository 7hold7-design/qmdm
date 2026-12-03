package com.qmdm.service.remote;

import com.qmdm.dto.remote.RemoteClaimRequest;
import com.qmdm.dto.remote.RemoteClaimResponse;
import com.qmdm.dto.remote.RemoteCloseRequest;
import com.qmdm.dto.remote.RemoteSessionDto;
import com.qmdm.dto.remote.RemoteSessionRequest;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.model.Command;
import com.qmdm.model.Configuration;
import com.qmdm.model.Device;
import com.qmdm.model.RemoteSession;
import com.qmdm.mqtt.MqttHealthService;
import com.qmdm.repository.ConfigurationRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.repository.RemoteSessionRepository;
import com.qmdm.service.DeviceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Сессии удалённого управления экрана (G10).
 *
 * <p><b>Что это.</b> Интерактивная сессия: администратор видит экран устройства «живьём» и
 * (при роли ADMIN) управляет им. В отличие от артефактов B3, где ответ приходит одним
 * результатом, здесь канал живёт всё время сессии, поэтому у неё есть статус, TTL и причина
 * закрытия.
 *
 * <p><b>Поток.</b>
 * <ol>
 *   <li>Панель запрашивает сессию → {@link #request} (проверки политики, запись {@code PENDING},
 *       push {@code START_REMOTE_CONTROL});</li>
 *   <li>устройство поднимает foreground-сервис с видимым уведомлением и подтверждает
 *       готовность → {@link #claim} (проверки повторно + одноразовый токен);</li>
 *   <li>сессия работает; в конце любая сторона закрывает её → {@link #close};</li>
 *   <li>администратор может остановить немедленно → {@link #stop}.</li>
 * </ol>
 *
 * <p><b>Безопасность (обязательные решения, {@code 04-security-mdm.md} §3.1).</b>
 * Управление (инъекция) — только {@code ROLE_ADMIN}: она позволяет нажать любую кнопку в UI
 * устройства, включая необратимые действия. Роль VIEWER не подключается к потоку вовсе.
 * Сессия невозможна при {@code disableScreenshots = true} в конфигурации — иначе политика
 * запрета снимков стала бы фикцией. Токен одноразовый, в БД только его SHA-256.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RemoteSessionService {

    /** Статусы, при которых сессия считается «живой» (занимает устройство). */
    private static final Set<String> LIVE_STATUSES =
            Set.of(RemoteSession.STATUS_PENDING, RemoteSession.STATUS_ACTIVE);

    private final RemoteSessionRepository sessionRepository;
    private final DeviceRepository deviceRepository;
    private final ConfigurationRepository configurationRepository;
    private final RemoteSessionTokenService tokenService;
    private final RemoteSessionSettingsService settingsService;
    private final DeviceService deviceService;
    private final DomainEventPublisher eventPublisher;
    /** Бизнес-метрики (G7): сессии удалённого управления — для дашборда. */
    private final com.qmdm.config.MdmMetrics metrics;
    /**
     * Реестр живых WebSocket-соединений. Зависимость односторонняя (реестр ничего не знает
     * о сервисе), поэтому цикла нет. Нужен, чтобы при закрытии сессии <b>сразу</b> закрыть и
     * оба соединения: иначе панель продолжала бы показывать последний кадр как живой.
     */
    private final com.qmdm.remote.RemoteSessionRegistry registry;
    /** Состояние MQTT-канала публикации: без него сессию невозможно доставить (F1). */
    private final MqttHealthService mqttHealth;

    // ================= Панель =================

    /**
     * Запрашивает сессию (RT1).
     *
     * <p>Проверки выполняются <b>до</b> создания команды: администратор получает понятную
     * причину отказа, а устройство — не получает заведомо невыполнимый запрос.
     *
     * @throws ResponseStatusException 404 — устройство не найдено;
     *                                 409 — версия Android ниже требуемой либо уже есть
     *                                 активная сессия на этом устройстве;
     *                                 403 — снимки экрана запрещены конфигурацией,
     *                                 либо роль не позволяет смотреть
     */
    @Transactional
    public RemoteSessionDto request(String deviceId, RemoteSessionRequest request,
                                    String requestedBy, boolean adminRole, boolean operatorRole) {
        // Роль влияет на САМ ФАКТ сессии: VIEWER не подключается к потоку ни в каком виде.
        if (!RemoteControlPolicy.canWatch(adminRole, operatorRole)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Недостаточно прав для просмотра экрана устройства");
        }

        Device device = deviceRepository.findByDeviceId(deviceId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Устройство не найдено"));

        String denial = RemoteControlPolicy.checkSessionAllowed(
                device.getApiLevel(), isScreenshotDisabled(device));
        if (denial != null) {
            log.warn("Remote session denied for device {}: {}", deviceId, denial);
            // Конкретный код важен для панели: 409 = «нельзя по устройству»,
            // 403 = «нельзя по политике». Разный смысл → разная реакция администратора.
            throw new ResponseStatusException(
                    denial.contains("запрещены") ? HttpStatus.FORBIDDEN : HttpStatus.CONFLICT,
                    denial);
        }

        // Вторая одновременная сессия запрещена: два администратора, жмущие кнопки на одном
        // экране, дают неуправляемое поведение, а «кто это сделал» по журналу не разобрать.
        List<RemoteSession> live =
                sessionRepository.findByDeviceIdAndStatusIn(deviceId, LIVE_STATUSES);
        if (!live.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "На устройстве уже есть активная сессия удалённого управления");
        }

        // F1: живой экран нельзя доставить 15-минутным опросом — TTL сессии (по умолчанию 600 с)
        // истекает раньше, чем устройство опросит сервер (900 с), а watchdog закрывает «мёртвую»
        // PENDING-сессию. Поэтому при недоступном MQTT честно отказываем СРАЗУ: вместо тихой
        // поломки («нажал — ничего не происходит») администратор получает причину.
        // Прод-инцидент 2026-12-03: бэкенд не мог публиковать (не совпал пароль брокера),
        // панель молчала, команды уходили только опросом.
        MqttHealthService.Snapshot mqtt = mqttHealth.snapshot();
        if (!mqtt.healthy()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "MQTT недоступен — сессия удалённого управления не запущена"
                            + (mqtt.lastError() != null ? " (" + mqtt.lastError() + ")" : "")
                            + ". Команды сейчас доставляются только 15-минутным опросом,"
                            + " для live-экрана это непригодно.");
        }

        boolean injectionAllowed = RemoteControlPolicy.canInject(adminRole);
        RemoteControlPolicy.EffectiveParams params = RemoteControlPolicy.resolveParams(
                request == null ? null : request.getFps(),
                request == null ? null : request.getMaxWidth(),
                request == null ? null : request.getMaxLongSide(),
                settingsService.getFps(),
                settingsService.getMaxWidth(),
                settingsService.getMaxLongSide(),
                settingsService.getTtlSeconds());

        RemoteSession session = new RemoteSession();
        session.setDeviceId(deviceId);
        session.setRequestedBy(truncate(requestedBy, 128));
        session.setStatus(RemoteSession.STATUS_PENDING);
        session.setFps(params.fps());
        session.setMaxWidth(params.maxWidth());
        session.setMaxLongSide(params.maxLongSide());
        session.setTtlSeconds(params.ttlSeconds());
        session.setInjectionAllowed(injectionAllowed);
        sessionRepository.save(session);
        // G7: факт запроса сессии — для дашборда (по причине закрытия считается отдельно).
        metrics.remoteSessionRequested();

        // Устройство «будим» командой. Ни токена, ни параметров кадров в push нет:
        // токен выдаётся отдельным HMAC-подписанным вызовом (claim).
        //
        // LinkedHashMap, а не Map.of: Map.of отвергает null-значения (NPE), а идентификатор
        // может быть ещё не присвоен, если сущность не дошла до flush. Падение в этом месте
        // выглядело бы как «сервер сломался», хотя сессия уже создана.
        Map<String, Object> commandParams = new LinkedHashMap<>();
        commandParams.put("sessionId", session.getId());
        // Срок жизни команды — не меньше сессии: контур устройств отдаёт по опросу только
        // PENDING, и «протухшая» через 5 минут команда выглядела бы в журнале необъяснимо.
        int commandTtlMinutes = Math.max(
                DeviceService.DEFAULT_COMMAND_TTL_MINUTES, (params.ttlSeconds() + 59) / 60);
        DeviceService.Delivery delivery = deviceService.sendCommandToDevice(deviceId,
                Command.CommandType.START_REMOTE_CONTROL, commandParams, commandTtlMinutes);

        // Гонка: канал мог «сломаться» между проверкой состояния и публикацией. Сессию не
        // оставляем — исключение откатывает транзакцию, поэтому «мёртвая» PENDING-запись не
        // блокирует повторный запуск (иначе админ получал бы 409 и не понимал причины).
        if (delivery != DeviceService.Delivery.PUBLISHED) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "MQTT недоступен: команда не доставлена — сессия удалённого управления не запущена");
        }

        eventPublisher.remoteSessionUpdated(session.getId(), deviceId, session.getStatus());

        log.info("Remote session requested: sessionId={} deviceId={} by={} injectionAllowed={} {}",
                session.getId(), deviceId, requestedBy, injectionAllowed,
                RemoteControlPolicy.describe(params));
        return RemoteSessionDto.fromEntity(session);
    }

    /** История сессий устройства (RT2). */
    @Transactional(readOnly = true)
    public List<RemoteSessionDto> listByDevice(String deviceId) {
        return sessionRepository.findByDeviceIdOrderByCreatedAtDesc(deviceId)
                .stream().map(RemoteSessionDto::fromEntity).collect(Collectors.toList());
    }

    /**
     * Останавливает сессию по требованию администратора (RT3).
     *
     * <p>Устройство получает {@code STOP_REMOTE_CONTROL} и обязано снять
     * уведомление-индикатор: работающая сессия без видимого признака недопустима
     * ({@code 04-security-mdm.md} §3.1).
     *
     * @throws ResponseStatusException 404 — сессия не найдена
     */
    @Transactional
    public RemoteSessionDto stop(Long sessionId, String requestedBy) {
        RemoteSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Сессия не найдена"));

        // Команду отправляем до смены статуса: устройство снимет индикатор.
        // LinkedHashMap по той же причине, что и в request: Map.of падает на null.
        Map<String, Object> stopParams = new LinkedHashMap<>();
        stopParams.put("sessionId", session.getId());
        deviceService.sendCommandToDevice(session.getDeviceId(),
                Command.CommandType.STOP_REMOTE_CONTROL, stopParams);

        closeInternal(session, RemoteSession.REASON_STOP);
        log.info("Remote session stopped by {}: sessionId={} deviceId={}",
                requestedBy, session.getId(), session.getDeviceId());
        return RemoteSessionDto.fromEntity(session);
    }

    // ================= Устройство =================

    /**
     * Подтверждение готовности устройства и выдача одноразового токена (R17).
     *
     * <p><b>Почему проверки повторяются.</b> Между запросом панели и ответом устройства
     * проходят секунды, но за это время конфигурация могла измениться (администратор мог
     * запретить снимки), а ОС устройства — оказаться ниже поддерживаемой. Токен выдаётся
     * только если все условия соблюдены <b>сейчас</b>.
     *
     * <p><b>Привязка к устройству.</b> Номер берётся из <b>пути</b> (устройство подтверждает
     * его HMAC-подписью), а не из тела: иначе одно устройство могло бы заявить готовность
     * за другое.
     *
     * @throws ResponseStatusException 404 — нет живой сессии для этого устройства;
     *                                 409 — версия Android ниже требуемой;
     *                                 403 — снимки экрана запрещены конфигурацией
     */
    @Transactional
    public RemoteClaimResponse claim(String number, RemoteClaimRequest request) {
        Device device = deviceRepository.findByDeviceId(number)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Устройство не найдено"));

        String denial = RemoteControlPolicy.checkSessionAllowed(
                device.getApiLevel(), isScreenshotDisabled(device));
        if (denial != null) {
            log.warn("Remote session claim denied for device {}: {}", number, denial);
            throw new ResponseStatusException(
                    denial.contains("запрещены") ? HttpStatus.FORBIDDEN : HttpStatus.CONFLICT,
                    denial);
        }

        // Ищем именно ЖИВУЮ сессию: подтверждение на закрытую сессию выдавать токен не должно,
        // иначе можно было бы «оживить» уже завершённый доступ к экрану.
        RemoteSession session = sessionRepository
                .findByDeviceIdAndStatusIn(number, LIVE_STATUSES).stream()
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Нет запрошенной сессии удалённого управления"));

        // Устройство сообщает свою версию — если она ниже требуемой, сессия не состоится:
        // заявленная в БД версия могла устареть.
        if (request != null && request.getApiLevel() != null
                && request.getApiLevel() < RemoteControlPolicy.MIN_API_LEVEL) {
            closeInternal(session, RemoteSession.REASON_ERROR);
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Устройство не поддерживает удалённое управление (требуется Android 11+)");
        }

        String token = tokenService.generateToken();
        session.setTokenHash(tokenService.hash(token));
        session.setStatus(RemoteSession.STATUS_ACTIVE);
        session.setStartedAt(LocalDateTime.now());
        sessionRepository.save(session);

        long ttlSeconds = session.getTtlSeconds() == null
                ? settingsService.getTtlSeconds() : session.getTtlSeconds();
        long expiresAtMs = System.currentTimeMillis() + ttlSeconds * 1000L;

        // maxWidth (legacy, ширина) и maxLongSide (площадь) отдаём оба: старые клиенты читают
        // первое, новые — второе. Значения берём из записи сессии (зафиксированы при запросе),
        // чтобы сессия шла по своим условиям, даже если настройку успели изменить.
        int effectiveWidth = session.getMaxWidth() == null
                ? settingsService.getMaxWidth() : session.getMaxWidth();
        int effectiveLongSide = session.getMaxLongSide() == null
                ? effectiveWidth : session.getMaxLongSide();

        eventPublisher.remoteSessionUpdated(session.getId(), number, RemoteSession.STATUS_ACTIVE);

        log.info("Remote session claimed: sessionId={} deviceId={} ttl={}s",
                session.getId(), number, ttlSeconds);

        return new RemoteClaimResponse(
                session.getId(),
                token,
                expiresAtMs,
                Instant.ofEpochMilli(expiresAtMs).atOffset(ZoneOffset.UTC).toString(),
                session.getFps() == null ? settingsService.getFps() : session.getFps(),
                effectiveWidth,
                effectiveLongSide,
                session.isInjectionAllowed(),
                // Путь потока: устройство подключается по нему, добавив токен в query.
                "/rest/remote/stream");
    }

    /**
     * Отчёт устройства о завершении сессии (R19).
     *
     * <p>Причина обязательна: без неё в журнале осталась бы запись {@code ACTIVE} и
     * невозможно было бы отличить «администратор остановил» от «связь пропала».
     *
     * @throws ResponseStatusException 404 — живой сессии для устройства нет
     */
    @Transactional
    public void close(String number, RemoteCloseRequest request) {
        RemoteSession session = sessionRepository
                .findByDeviceIdAndStatusIn(number, LIVE_STATUSES).stream()
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Активной сессии не найдено"));

        if (request != null && request.getFramesSent() != null) {
            // Сохраняем АГРЕГАТ (счётчик). Сами кадры не принимаем и не храним: сессия live-only.
            session.setFramesSent(request.getFramesSent());
        }
        if (request != null && request.getErrorMessage() != null) {
            session.setErrorMessage(truncate(request.getErrorMessage(), 512));
        }

        String reason = request == null || request.getReason() == null
                ? RemoteSession.REASON_ERROR : request.getReason();

        if (RemoteSession.REASON_ERROR.equals(reason)) {
            // Сбой — отдельный статус: в панели «завершено штатно» и «сломалось» должны
            // различаться, иначе индикатор сбоя неотличим от нормального закрытия.
            session.setStatus(RemoteSession.STATUS_FAILED);
            session.setCloseReason(RemoteSession.REASON_ERROR);
            session.setClosedAt(LocalDateTime.now());
            // Если устройство не прислало счётчик — берём серверный (техдолг №37).
            if (session.getFramesSent() == null) {
                session.setFramesSent(registry.framesSent(session.getId()));
            }
            sessionRepository.save(session);
            registry.closeSession(session.getId());
            eventPublisher.remoteSessionUpdated(session.getId(), number,
                    RemoteSession.STATUS_FAILED);
        } else {
            closeInternal(session, reason);
        }

        log.info("Remote session closed by device: sessionId={} deviceId={} reason={} frames={}",
                session.getId(), number, reason, session.getFramesSent());
    }

    /**
     * Проверяет, что панель вправе подключиться к потоку этой сессии (перед выдачей тикета).
     *
     * <p><b>Зачем отдельная проверка.</b> Тикет выдаётся <i>заранее</i>, и если бы он выдавался
     * «вслепую», панель получала бы ключ, который затем отклоняется на рукопожатии — то есть
     * отказ выглядел бы как сбой соединения, а не как запрет. Здесь те же условия проверены
     * до выдачи, поэтому пользователь видит понятную причину.
     *
     * @throws ResponseStatusException 404 — сессии нет; 403 — роль не допущена к просмотру;
     *                                 409 — сессия уже завершена
     */
    @Transactional(readOnly = true)
    public void assertStreamAccessible(Long sessionId, String username,
                                       boolean hasAdminRole, boolean hasOperatorRole) {
        if (!RemoteControlPolicy.canWatch(hasAdminRole, hasOperatorRole)) {
            // VIEWER не подключается вовсе: роль «только чтение» не имеет причины видеть
            // живое изображение чужого экрана.
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Просмотр сессии доступен ролям ADMIN и OPERATOR");
        }
        RemoteSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Сессия не найдена"));
        if (RemoteSession.STATUS_CLOSED.equals(session.getStatus())
                || RemoteSession.STATUS_FAILED.equals(session.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Сессия уже завершена");
        }
        log.debug("Remote session {}: stream access granted to {}", sessionId, username);
    }

    /** Живая сессия устройства, если есть (для watchdog и проверок подключения). */
    @Transactional(readOnly = true)
    public Optional<RemoteSession> findLiveByDevice(String deviceId) {
        return sessionRepository.findByDeviceIdAndStatusIn(deviceId, LIVE_STATUSES)
                .stream().findFirst();
    }

    /** Сессия по идентификатору (для проверок WebSocket-подключения). */
    @Transactional(readOnly = true)
    public Optional<RemoteSession> findById(Long sessionId) {
        if (sessionId == null) {
            return Optional.empty();
        }
        return sessionRepository.findById(sessionId);
    }

    /**
     * Сессия по предъявленному токену.
     *
     * <p>Поиск идёт по индексу {@code token_hash} (иначе пришлось бы перебирать таблицу), но
     * итоговое сравнение выполняется <b>constant-time</b> через
     * {@link RemoteSessionTokenService#matches}: индекс ускоряет поиск, но не заменяет защиту
     * от timing-атак ({@code 04-security-mdm.md} §5.4). Найденная запись проверяется повторно —
     * так значение из индекса не «проходит» мимо сверки.
     */
    @Transactional(readOnly = true)
    public Optional<RemoteSession> findByPresentedToken(String presentedToken) {
        if (presentedToken == null || presentedToken.isEmpty()) {
            return Optional.empty();
        }
        String hash = tokenService.hash(presentedToken);
        return sessionRepository.findByTokenHash(hash)
                .filter(session -> tokenService.matches(presentedToken, session.getTokenHash()));
    }

    /**
     * Закрывает сессию из-за разрыва транспорта (WebSocket устройства закрылся).
     *
     * <p><b>Почему сразу, а не по таймауту.</b> С закрытым сокетом снимать нечем: сессия,
     * оставленная «в живых», вводила бы в заблуждение панель (показ последнего кадра как
     * живого) и блокировала повторный запрос на устройство (409 «уже есть активная сессия»).
     */
    @Transactional
    public void closeByTransportLoss(Long sessionId, String detail) {
        RemoteSession session = sessionRepository.findById(sessionId).orElse(null);
        if (session == null) {
            return;
        }
        if (RemoteSession.STATUS_CLOSED.equals(session.getStatus())
                || RemoteSession.STATUS_FAILED.equals(session.getStatus())) {
            return;
        }
        session.setStatus(RemoteSession.STATUS_FAILED);
        session.setCloseReason(RemoteSession.REASON_ERROR);
        session.setErrorMessage(truncate("Транспорт закрыт: " + (detail == null ? "" : detail), 512));
        session.setClosedAt(LocalDateTime.now());
        // Кадры: отчёт устройства приоритетен; серверный счётчик — fallback (техдолг №37),
        // потому что с обрывом транспорта отчёт не придёт.
        if (session.getFramesSent() == null) {
            session.setFramesSent(registry.framesSent(sessionId));
        }
        sessionRepository.save(session);
        // Реестр закрывает и оставшееся соединение (панель), чтобы она узнала сразу.
        registry.closeSession(sessionId);
        eventPublisher.remoteSessionUpdated(sessionId, session.getDeviceId(),
                RemoteSession.STATUS_FAILED);
        log.info("Remote session {} failed: transport closed ({})", sessionId, detail);
    }

    /**
     * Закрывает сессию, фиксируя причину. Идемпотентно: повторный вызов не переписывает
     * уже зафиксированную причину — иначе журнал терял бы первоначальную (а именно она
     * нужна при разборе инцидента).
     */
    private void closeInternal(RemoteSession session, String reason) {
        if (RemoteSession.STATUS_CLOSED.equals(session.getStatus())
                || RemoteSession.STATUS_FAILED.equals(session.getStatus())) {
            return;
        }
        // Число кадров: приоритет у отчёта УСТРОЙСТВА (оно — источник истины). Серверный
        // счётчик (техдолг №37) применяется только если устройство не отчиталось —
        // при остановке с панели отчёт уже не дойдёт (404), и без этого framesSent остался
        // бы пустым, хотя кадры шли. Читаем ДО registry.closeSession: тот удаляет счётчик.
        if (session.getFramesSent() == null) {
            session.setFramesSent(registry.framesSent(session.getId()));
        }
        session.setStatus(RemoteSession.STATUS_CLOSED);
        session.setCloseReason(reason);
        session.setClosedAt(LocalDateTime.now());
        sessionRepository.save(session);
        // Живые соединения закрываем тем же действием: иначе панель и устройство держали бы
        // открытые сокеты «закрытой» сессии, а панель показывала бы последний кадр как живой.
        registry.closeSession(session.getId());
        eventPublisher.remoteSessionUpdated(session.getId(), session.getDeviceId(),
                RemoteSession.STATUS_CLOSED);
        // G7: метрика закрытия сессии (по причине: STOP/TTL/ERROR/...).
        metrics.remoteSessionClosed(reason);
    }

    /** Читает {@code disableScreenshots} из конфигурации устройства (по умолчанию — разрешено). */
    private boolean isScreenshotDisabled(Device device) {
        String configurationId = device.getConfigurationId();
        if (configurationId == null || configurationId.isBlank()) {
            // Политики нет — запрета нет. Отсутствие конфигурации не должно давать
            // «403 по умолчанию»: без политики запрещать нечем.
            return false;
        }
        return configurationRepository.findById(configurationId)
                .map(Configuration::getDisableScreenshots)
                .orElse(false);
    }

    /** Усечение до длины колонки: значение формирует вызывающий код, но БД не должна падать. */
    private static String truncate(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max);
    }
}
