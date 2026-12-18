package com.qmdm.controller;

import com.qmdm.dto.message.MessageBroadcastDto;
import com.qmdm.dto.message.MessageDeliveryDto;
import com.qmdm.dto.message.MessageRecipientsDto;
import com.qmdm.dto.message.MessageSendRequest;
import com.qmdm.dto.message.MessageSendResponse;
import com.qmdm.service.AuditService;
import com.qmdm.service.message.MessageService;
import com.qmdm.service.message.MessageTargetPolicy;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Сообщения администратора: рассылка на парк / группу (с поддеревом) / конфигурацию / устройство.
 *
 * <p><b>Почему только ADMIN.</b> Текст сообщения видят все пользователи устройств, и он выглядит
 * как системное уведомление MDM: это канал массовой коммуникации (в т.ч. риск фишинга «от имени
 * администратора»). Поэтому право — как у остальных массовых операций панели
 * ({@code /api/admin/**}), а факт отправки пишется в аудит ({@code 04-security-mdm.md} §7).
 *
 * <p><b>Текста в аудите нет</b> — только цель, число получателей и длина текста: сообщение может
 * содержать что угодно, и складывать это в журнал административных действий не нужно.
 */
@Slf4j
@RestController
@RequestMapping("/api/messages")
@RequiredArgsConstructor
public class MessageController {

    private final MessageService messageService;
    private final AuditService auditService;

    /**
     * Предпросмотр получателей: сколько устройств получит сообщение и первые номера.
     * Панель показывает это <b>до</b> отправки — массовая операция не должна быть «вслепую».
     */
    @GetMapping("/recipients")
    @PreAuthorize("hasRole('ADMIN')")
    public MessageRecipientsDto recipients(
            @RequestParam String target,
            @RequestParam(required = false) String deviceId,
            @RequestParam(required = false) String groupId,
            @RequestParam(required = false) String configurationId,
            @RequestParam(defaultValue = "false") boolean includeInactive) {

        MessageSendRequest request = new MessageSendRequest();
        request.setTarget(target);
        request.setDeviceId(deviceId);
        request.setGroupId(groupId);
        request.setConfigurationId(configurationId);
        request.setIncludeInactive(includeInactive);
        return messageService.preview(request);
    }

    /** Создаёт рассылку: по команде на устройство; публикация — после коммита (см. {@code MessageService}). */
    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public MessageSendResponse send(@Valid @RequestBody MessageSendRequest request) {
        MessageService.SendResult result = messageService.send(request, currentUsername());

        auditService.record(AuditService.ACTION_MESSAGE_SEND, AuditService.ENTITY_MESSAGE, result.messageId(),
                auditDetails(request, result));

        MessageSendResponse response = new MessageSendResponse();
        response.setMessageId(result.messageId());
        response.setRecipients(result.recipients());
        response.setTruncated(result.truncated());
        return response;
    }

    /** История рассылок со статистикой доставки (Этап 2). */
    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public Page<MessageBroadcastDto> history(@RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size) {
        return messageService.history(page, size);
    }

    /** Детализация: статус по каждому устройству рассылки. */
    @GetMapping("/{id}/deliveries")
    @PreAuthorize("hasRole('ADMIN')")
    public Page<MessageDeliveryDto> deliveries(@PathVariable String id,
                                               @RequestParam(defaultValue = "0") int page,
                                               @RequestParam(defaultValue = "50") int size) {
        return messageService.deliveries(id, page, size);
    }

    /**
     * Отмена недоставленных: устройство не получит сообщение, которое ещё не забрало.
     * Массовая операция → аудит (без текста сообщения).
     */
    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasRole('ADMIN')")
    public MessageBroadcastDto cancel(@PathVariable String id) {
        MessageBroadcastDto result = messageService.cancel(id);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("scope", "cancel");
        details.put("pending", result.getStats() == null ? 0 : result.getStats().getPending());
        auditService.record(AuditService.ACTION_UPDATE, AuditService.ENTITY_MESSAGE, id, details);
        return result;
    }

    /** Детали аудита: без текста сообщения — только метаданные ({@code 04-security-mdm.md} §7). */
    private Map<String, Object> auditDetails(MessageSendRequest request, MessageService.SendResult result) {
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("target", request.getTarget() == null
                ? "" : request.getTarget().trim().toUpperCase(Locale.ROOT));
        details.put("recipients", result.recipients());
        details.put("severity", MessageTargetPolicy.normalizeSeverity(request.getSeverity()));
        details.put("requireAck", Boolean.TRUE.equals(request.getRequireAck()));
        details.put("textLength", request.getText() == null ? 0 : request.getText().trim().length());
        details.put("truncated", result.truncated());
        return details;
    }

    /** Логин администратора из контекста безопасности (пароль/токен не сохраняются). */
    private String currentUsername() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : null;
    }
}
