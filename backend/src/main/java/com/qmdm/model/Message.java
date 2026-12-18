package com.qmdm.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Рассылка сообщения администратора (Этап 2): одна запись на всю отправку.
 *
 * <p><b>Зачем отдельная сущность.</b> Транспорт — по команде {@code SHOW_MESSAGE} на устройство
 * ({@code commands.message_id} → {@link Command#getMessageId()}), поэтому «рассылка» как объект
 * иначе не существует: её нельзя ни показать в истории со статистикой, ни отменить.
 *
 * <p><b>Текст хранится здесь один раз</b> и дублируется в {@code commands.parameters} только для
 * доставки (устройство получает payload из команды). В логи и аудит текст не пишется
 * ({@code 04-security-mdm.md} §7).
 */
@Entity
@Table(name = "messages")
@Data
@NoArgsConstructor
public class Message {

    @Id
    @Column(length = 36, nullable = false)
    private String id;

    /** Логин администратора-отправителя (секретов нет). */
    @Column(name = "created_by", length = 128)
    private String createdBy;

    @Column(length = 120)
    private String title;

    /** Текст сообщения (показывается пользователю как plain-text). */
    @Column(columnDefinition = "text")
    private String body;

    @Column(length = 16, nullable = false)
    private String severity = "INFO";

    /** Требуется ли подтверждение «Ознакомлен». */
    @Column(name = "require_ack", nullable = false)
    private Boolean requireAck = Boolean.FALSE;

    /** {@code DEVICE} | {@code GROUP} | {@code CONFIGURATION} | {@code ALL} — только для истории. */
    @Column(length = 16, nullable = false)
    private String target;

    /** Идентификатор цели (номер устройства / узел / конфигурация) — для понимания «кому ушло». */
    @Column(name = "target_id", length = 64)
    private String targetId;

    /** Сколько устройств получило команду (после потолка получателей). */
    @Column(nullable = false)
    private Integer recipients = 0;

    /** Получателей было больше потолка. */
    @Column(nullable = false)
    private Boolean truncated = Boolean.FALSE;

    /** Рассылка отменена: недоставленные команды закрыты, устройство их не получит. */
    @Column(nullable = false)
    private Boolean cancelled = Boolean.FALSE;

    @CreationTimestamp
    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    /** Срок актуальности рассылки (совпадает с TTL команд). */
    @Column(name = "expires_at")
    private LocalDateTime expiresAt;
}
