package com.qmdm.service.message;

import com.qmdm.dto.hmdm.MessageAckRequest;
import com.qmdm.dto.message.MessageBroadcastDto;
import com.qmdm.dto.message.MessageDeliveryDto;
import com.qmdm.dto.message.MessageRecipientsDto;
import com.qmdm.dto.message.MessageSendRequest;
import com.qmdm.event.DomainEventPublisher;
import com.qmdm.model.Command;
import com.qmdm.model.Device;
import com.qmdm.model.Message;
import com.qmdm.mqtt.MqttPublisher;
import com.qmdm.repository.CommandRepository;
import com.qmdm.repository.DeviceRepository;
import com.qmdm.repository.MessageRepository;
import com.qmdm.service.DeviceService;
import com.qmdm.service.GroupService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Рассылка сообщений: парк / группа (с поддеревом) / конфигурация / устройство.
 *
 * <p><b>Почему транспорт — очередь команд, а не «просто MQTT».</b> Публикация в брокер означает
 * «брокер принял», а не «устройство получило». Клиент держит persistent-сессию
 * ({@code cleanSession=false}), поэтому офлайн-устройство получит QoS-1 сообщение из очереди
 * брокера — но лишь пока сессия не истекла ({@code persistent_client_expiration 1d}).
 * Дольше суток офлайна, после сброса сессии или при недоступном брокере доставка возможна
 * <b>только опросом</b> ({@code GET /rest/notifications/device/{number}} раз в 15 минут).
 * Поэтому сообщение становится командой {@code SHOW_MESSAGE} с TTL и остаётся {@code PENDING},
 * пока устройство её не подтвердит ({@link #acknowledge}).
 *
 * <p>Разбор решений — {@code memory-bank/adr-026-message-delivery.md}; спецификация —
 * {@code memory-bank/plan-fleet-messages.md}.
 *
 * <p><b>Секреты и приватность.</b> Текст сообщения не пишется ни в логи, ни в аудит — только
 * {@code messageId}, длина и число получателей ({@code 04-security-mdm.md} §7).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MessageService {

    private final DeviceRepository deviceRepository;
    private final GroupService groupService;
    private final DeviceService deviceService;
    private final CommandRepository commandRepository;
    /** История рассылок (Этап 2): текст хранится один раз, здесь же — статистика и отмена. */
    private final MessageRepository messageRepository;
    private final MqttPublisher mqttPublisher;
    /** Событие «команда изменила статус» — панель обновляет карточку устройства (SSE). */
    private final DomainEventPublisher eventPublisher;

    /** Результат создания рассылки (в ответ панели и в аудит). */
    public record SendResult(String messageId, int recipients, boolean truncated) {
    }

    /** Готовая к публикации команда конкретного устройства. */
    private record Prepared(String deviceId, DeviceService.PreparedCommand command) {
    }

    /** Пачка bulk-операций: 20 000 получателей за раз не должны упираться в лимиты запроса. */
    private static final int BULK_CHUNK = 1000;

    /** Верхний предел страницы истории/детализации ({@code 02-server-backend.md} §2.5). */
    static final int MAX_PAGE_SIZE = 500;

    /** Предпросмотр: кому уйдёт сообщение — без записи в БД и без отправки. */
    @Transactional(readOnly = true)
    public MessageRecipientsDto preview(MessageSendRequest request) {
        MessageTargetPolicy.Selection selection = selectRecipients(request);
        MessageRecipientsDto dto = new MessageRecipientsDto();
        dto.setCount(selection.deviceIds().size());
        dto.setLimit(MessageTargetPolicy.MAX_RECIPIENTS);
        dto.setTruncated(selection.truncated());
        dto.setSample(selection.deviceIds().stream()
                .limit(MessageTargetPolicy.SAMPLE_SIZE)
                .toList());
        return dto;
    }

    /**
     * Создаёт рассылку: по одной команде {@code SHOW_MESSAGE} на устройство и публикация
     * MQTT <b>после коммита</b>.
     *
     * @param username логин отправителя (в {@code from} сообщения и в аудите; секретов нет)
     * @throws ResponseStatusException 400 — получатели не найдены; 403 — лицензия блокирует команды;
     *                                 404 — узел группы не найден
     */
    @Transactional
    public SendResult send(MessageSendRequest request, String username) {
        MessageTargetPolicy.Selection selection = selectRecipients(request);
        if (selection.deviceIds().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Получатели не найдены");
        }

        String messageId = UUID.randomUUID().toString();
        int ttlMinutes = MessageTargetPolicy.normalizeTtl(request.getTtlMinutes());
        Map<String, Object> parameters = buildParameters(request, messageId, username);

        // Запись рассылки (Этап 2). Без неё «одной отправки» не существует: команд много, а показать
        // историю, посчитать статистику и отменить недоставленное можно только привязав их к чему-то.
        Message broadcast = new Message();
        broadcast.setId(messageId);
        broadcast.setCreatedBy(username);
        broadcast.setTitle((String) parameters.get("title"));
        broadcast.setBody((String) parameters.get("text"));
        broadcast.setSeverity((String) parameters.get("severity"));
        broadcast.setRequireAck(Boolean.TRUE.equals(parameters.get("requireAck")));
        broadcast.setTarget(request.getTarget().trim().toUpperCase(Locale.ROOT));
        broadcast.setTargetId(targetIdOf(request));
        broadcast.setRecipients(selection.deviceIds().size());
        broadcast.setTruncated(selection.truncated());
        broadcast.setExpiresAt(LocalDateTime.now().plusMinutes(ttlMinutes));
        messageRepository.save(broadcast);

        List<Prepared> prepared = new ArrayList<>(selection.deviceIds().size());
        for (String deviceId : selection.deviceIds()) {
            // prepareCommandToDevice: лицензия, TTL, запись команды и push-маппинг. Запись идёт
            // в НАШУ транзакцию — при откате не останется ни команды, ни опубликованного push.
            DeviceService.PreparedCommand command = deviceService.prepareCommandToDevice(
                    deviceId, Command.CommandType.SHOW_MESSAGE, parameters, ttlMinutes);
            prepared.add(new Prepared(deviceId, command));
        }
        assignMessageId(messageId, prepared);

        registerPublishAfterCommit(messageId, prepared);

        log.info("Fleet message {} prepared: recipients={} ttl={}min severity={} requireAck={} textLength={}",
                messageId, prepared.size(), ttlMinutes, parameters.get("severity"),
                parameters.get("requireAck"),
                parameters.get("text") == null ? 0 : String.valueOf(parameters.get("text")).length());
        return new SendResult(messageId, prepared.size(), selection.truncated());
    }

    /**
     * Подтверждение сообщения устройством: {@code DELIVERED} (показано) или {@code READ}
     * (пользователь нажал «Ознакомлен»).
     *
     * <p>Идемпотентно и назад не «откатывается»: повторное {@code DELIVERED} не стирает
     * {@code COMPLETED}, а чужую команду подтвердить нельзя — номер устройства берётся
     * из пути запроса ({@code 04-security-mdm.md} §2.2).
     *
     * @return {@code false} — команда не найдена, не является сообщением или принадлежит другому устройству
     */
    @Transactional
    public boolean acknowledge(String deviceNumber, MessageAckRequest ack) {
        Command command = commandRepository.findById(ack.getCommandId()).orElse(null);
        if (command == null || command.getType() != Command.CommandType.SHOW_MESSAGE) {
            return false;
        }
        if (deviceNumber == null || !deviceNumber.equals(command.getDeviceId())) {
            return false;
        }

        if ("READ".equalsIgnoreCase(ack.getStatus())) {
            if (command.getStatus() != Command.CommandStatus.COMPLETED) {
                command.setStatus(Command.CommandStatus.COMPLETED);
                command.setCompletedAt(LocalDateTime.now());
            }
        } else if (command.getStatus() == Command.CommandStatus.PENDING
                || command.getStatus() == Command.CommandStatus.SENT) {
            command.setStatus(Command.CommandStatus.DELIVERED);
        }
        if (command.getSentAt() == null) {
            command.setSentAt(LocalDateTime.now());
        }
        commandRepository.save(command);
        eventPublisher.commandStatus(deviceNumber, command.getId());
        log.info("Message ack accepted: command={} device={} status={}",
                command.getId(), deviceNumber, command.getStatus());
        return true;
    }

    /**
     * Отбор получателей по цели запроса.
     *
     * <p>«Группа» = узел <b>и всё поддерево</b>: дерево групп (V37) существует, и администратор
     * ожидает, что сообщение дойдёт и до подгрупп (та же семантика, что в списке устройств
     * с {@code includeDescendants}).
     */
    private MessageTargetPolicy.Selection selectRecipients(MessageSendRequest request) {
        String target = request.getTarget() == null
                ? "" : request.getTarget().trim().toUpperCase(Locale.ROOT);
        List<Device> devices = switch (target) {
            case "DEVICE" -> deviceRepository.findByDeviceId(require(request.getDeviceId(), "deviceId"))
                    .map(List::of)
                    .orElse(List.of());
            case "GROUP" -> {
                List<String> groupIds = groupService.subtreeIds(require(request.getGroupId(), "groupId"));
                yield deviceRepository.findByGroupIdIn(groupIds);
            }
            case "CONFIGURATION" -> deviceRepository.findByConfigurationId(
                    require(request.getConfigurationId(), "configurationId"));
            case "ALL" -> deviceRepository.findAll();
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Неизвестная цель рассылки");
        };

        List<MessageTargetPolicy.Candidate> candidates = devices.stream()
                .map(device -> new MessageTargetPolicy.Candidate(
                        device.getDeviceId(),
                        device.getStatus() == null ? null : device.getStatus().name()))
                .toList();
        return MessageTargetPolicy.select(candidates, Boolean.TRUE.equals(request.getIncludeInactive()));
    }

    private String require(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Не указан параметр: " + field);
        }
        return value.trim();
    }

    /**
     * История рассылок со статистикой доставки.
     *
     * <p>Статистика считается <b>одним</b> агрегатным запросом на страницу (не по запросу на строку):
     * иначе история из 20 рассылок делала бы 20 обращений к БД.
     */
    @Transactional(readOnly = true)
    public Page<MessageBroadcastDto> history(int page, int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Message> broadcastPage = messageRepository.findAllByOrderByCreatedAtDesc(pageable);
        List<String> ids = broadcastPage.getContent().stream().map(Message::getId).toList();
        Map<String, MessageStatsPolicy.Stats> stats = ids.isEmpty()
                ? Map.of()
                : MessageStatsPolicy.statsByMessage(ids, commandRepository.countByStatusForMessages(ids));
        return broadcastPage.map(broadcast -> toDto(broadcast, stats.get(broadcast.getId())));
    }

    /** Верхний предел выгрузки истории: совпадает с лимитом отчётов ({@code ReportService.MAX_ROWS}). */
    static final int EXPORT_MAX = 10_000;

    /**
     * История рассылок для CSV-отчёта: тот же маппинг и тот же агрегат, что у панели, но с лимитом
     * отчёта — кламп страницы панели ({@code 500}) здесь не применяется, иначе выгрузка молча
     * обрезалась бы до одной страницы.
     */
    @Transactional(readOnly = true)
    public List<MessageBroadcastDto> historyForExport(int limit) {
        int capped = Math.min(Math.max(limit, 1), EXPORT_MAX);
        Pageable pageable = PageRequest.of(0, capped, Sort.by(Sort.Direction.DESC, "createdAt"));
        List<Message> broadcasts = messageRepository.findAllByOrderByCreatedAtDesc(pageable).getContent();
        List<String> ids = broadcasts.stream().map(Message::getId).toList();
        Map<String, MessageStatsPolicy.Stats> stats = ids.isEmpty()
                ? Map.of()
                : MessageStatsPolicy.statsByMessage(ids, commandRepository.countByStatusForMessages(ids));
        return broadcasts.stream().map(b -> toDto(b, stats.get(b.getId()))).toList();
    }

    /** Детализация рассылки: что сделало каждое устройство (номера устройств — не секрет). */
    @Transactional(readOnly = true)
    public Page<MessageDeliveryDto> deliveries(String messageId, int page, int size) {
        requireMessage(messageId);
        Pageable pageable = PageRequest.of(Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE));
        return commandRepository.findByMessageIdOrderByDeviceIdAsc(messageId, pageable)
                .map(MessageService::toDeliveryDto);
    }

    /**
     * Отмена рассылки: недоставленные команды закрываются ({@code PENDING → EXPIRED}), и устройство
     * их не получит.
     *
     * <p><b>Чего отмена не делает</b> (и панель об этом говорит): сообщение, которое устройство уже
     * забрало (SENT/DELIVERED/COMPLETED), отозвать нельзя — оно у человека. Идемпотентна: повторный
     * вызов просто возвращает текущее состояние.
     */
    @Transactional
    public MessageBroadcastDto cancel(String messageId) {
        Message broadcast = requireMessage(messageId);
        if (!Boolean.TRUE.equals(broadcast.getCancelled())) {
            int closed = commandRepository.cancelPendingByMessageId(messageId,
                    Command.CommandStatus.PENDING, Command.CommandStatus.EXPIRED);
            broadcast.setCancelled(true);
            messageRepository.save(broadcast);
            log.info("Message {} cancelled: {} pending command(s) closed", messageId, closed);
        }
        return currentState(broadcast);
    }

    /** Рассылка по id или 404 (панель могла прислать устаревший идентификатор). */
    private Message requireMessage(String messageId) {
        if (messageId == null || messageId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Не указан идентификатор рассылки");
        }
        return messageRepository.findById(messageId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Рассылка не найдена"));
    }

    /** Текущее состояние рассылки со статистикой (для ответа на отмену и повторных вызовов). */
    private MessageBroadcastDto currentState(Message broadcast) {
        MessageStatsPolicy.Stats stats = MessageStatsPolicy.fromCounts(broadcast.getId(),
                commandRepository.countByStatusForMessages(List.of(broadcast.getId())));
        return toDto(broadcast, stats);
    }

    private MessageBroadcastDto toDto(Message broadcast, MessageStatsPolicy.Stats stats) {
        MessageBroadcastDto dto = new MessageBroadcastDto();
        dto.setId(broadcast.getId());
        dto.setCreatedBy(broadcast.getCreatedBy());
        dto.setTitle(broadcast.getTitle());
        dto.setBody(broadcast.getBody());
        dto.setSeverity(broadcast.getSeverity());
        dto.setRequireAck(broadcast.getRequireAck());
        dto.setTarget(broadcast.getTarget());
        dto.setTargetId(broadcast.getTargetId());
        dto.setRecipients(broadcast.getRecipients());
        dto.setTruncated(broadcast.getTruncated());
        dto.setCancelled(broadcast.getCancelled());
        dto.setCreatedAt(broadcast.getCreatedAt());
        dto.setExpiresAt(broadcast.getExpiresAt());

        MessageBroadcastDto.Stats statsDto = new MessageBroadcastDto.Stats();
        if (stats != null) {
            statsDto.setRecipients(stats.recipients());
            statsDto.setPending(stats.pending());
            statsDto.setDelivered(stats.delivered());
            statsDto.setRead(stats.read());
            statsDto.setFailed(stats.failed());
        }
        dto.setStats(statsDto);
        return dto;
    }

    private static MessageDeliveryDto toDeliveryDto(Command command) {
        MessageDeliveryDto dto = new MessageDeliveryDto();
        dto.setDeviceId(command.getDeviceId());
        dto.setStatus(command.getStatus() == null ? null : command.getStatus().name());
        dto.setSentAt(command.getSentAt());
        dto.setCompletedAt(command.getCompletedAt());
        dto.setErrorMessage(command.getErrorMessage());
        return dto;
    }

    /** Идентификатор цели для истории: по нему видно, кому именно ушла рассылка. */
    private String targetIdOf(MessageSendRequest request) {
        String target = request.getTarget() == null ? "" : request.getTarget().trim().toUpperCase(Locale.ROOT);
        return switch (target) {
            case "DEVICE" -> request.getDeviceId();
            case "GROUP" -> request.getGroupId();
            case "CONFIGURATION" -> request.getConfigurationId();
            default -> null;
        };
    }

    /**
     * Привязывает созданные команды к рассылке (колонка {@code commands.message_id}).
     *
     * <p>Одним bulk-update на пачку: по этой колонке считаются агрегаты истории и работает отмена
     * недоставленных — разбор JSONB в запросах был бы native-SQL (риск виден только на проде).
     */
    private void assignMessageId(String messageId, List<Prepared> prepared) {
        List<String> ids = prepared.stream()
                .map(item -> item.command().id())
                .filter(Objects::nonNull)
                .toList();
        for (int i = 0; i < ids.size(); i += BULK_CHUNK) {
            commandRepository.assignMessageId(messageId,
                    ids.subList(i, Math.min(i + BULK_CHUNK, ids.size())));
        }
    }

    /** Параметры команды: то, что уходит устройству в payload (текст обрезан по длине). */
    private Map<String, Object> buildParameters(MessageSendRequest request, String messageId, String username) {
        Map<String, Object> parameters = new LinkedHashMap<>();
        parameters.put("messageId", messageId);
        parameters.put("from", username);
        parameters.put("title", MessageTargetPolicy.truncate(request.getTitle(), MessageTargetPolicy.MAX_TITLE_LENGTH));
        parameters.put("text", MessageTargetPolicy.truncate(request.getText(), MessageTargetPolicy.MAX_TEXT_LENGTH));
        parameters.put("severity", MessageTargetPolicy.normalizeSeverity(request.getSeverity()));
        parameters.put("requireAck", Boolean.TRUE.equals(request.getRequireAck()));
        return parameters;
    }

    /**
     * Публикует команды <b>после коммита</b> и только через MQTT — записей в БД здесь нет.
     *
     * <p><b>Почему не в транзакции.</b> Публикация внутри транзакции отправила бы сообщение людям
     * даже при откате рассылки; а запись в {@code afterCommit} обычным путём молча не коммитится
     * ({@code 02-server-backend.md} §6a.4) — поэтому здесь исключительно побочный эффект.
     */
    private void registerPublishAfterCommit(String messageId, List<Prepared> prepared) {
        Runnable publish = () -> {
            int published = 0;
            for (Prepared item : prepared) {
                if (item.command().push() == null) {
                    continue;
                }
                if (mqttPublisher.publishPushMessage(item.deviceId(), item.command().push())) {
                    published++;
                }
            }
            // Это не «доставлено», а «брокер принял»: остальные заберут опросом (≤15 минут).
            log.info("Fleet message {} published via MQTT: {}/{} devices (rest will poll)",
                    messageId, published, prepared.size());
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    publish.run();
                }
            });
        } else {
            publish.run();
        }
    }
}
