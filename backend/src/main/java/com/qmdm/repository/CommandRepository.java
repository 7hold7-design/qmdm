package com.qmdm.repository;

import com.qmdm.model.Command;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Repository
public interface CommandRepository extends JpaRepository<Command, String> {
    
    List<Command> findByDeviceIdAndStatus(String deviceId, Command.CommandStatus status);
    
    List<Command> findByDeviceIdOrderByCreatedAtDesc(String deviceId);
    
    @Query("SELECT COUNT(c) FROM Command c WHERE c.createdAt > :since")
    long countByCreatedAtAfter(@Param("since") LocalDateTime since);
    
    @Query("SELECT COUNT(c) FROM Command c WHERE c.status = :status AND c.createdAt > :since")
    long countByStatusAndCreatedAtAfter(
        @Param("status") Command.CommandStatus status, 
        @Param("since") LocalDateTime since);
    
    @Query("SELECT c FROM Command c WHERE c.status = 'PENDING' AND c.expiresAt < :now")
    List<Command> findExpiredCommands(@Param("now") LocalDateTime now);

    /**
     * Команды к выдаче устройству: только {@code PENDING} и <b>не просроченные</b>.
     *
     * <p><b>Зачем фильтр по сроку.</b> Иначе просроченная команда выдавалась бы устройству
     * при первом же опросе — через дни после того, как стала неактуальной (для сообщений
     * администратора это «сегодня до 18:00», приехавшее через неделю). Закрытие просроченных
     * записей — {@code CommandExpiryJob}; фильтр здесь — «второй замок»: между запусками джобы
     * (раз в час) команда уже не уйдёт.
     */
    @Query("SELECT c FROM Command c WHERE c.deviceId = :deviceId AND c.status = 'PENDING' "
            + "AND (c.expiresAt IS NULL OR c.expiresAt > :now)")
    List<Command> findPendingForDelivery(@Param("deviceId") String deviceId, @Param("now") LocalDateTime now);

    // ==================== Рассылки сообщений (Этап 2) ====================

    /**
     * Агрегат по статусам для набора рассылок — <b>один</b> запрос на страницу истории
     * (иначе был бы N+1: по запросу на каждую рассылку).
     *
     * @return строки {@code [messageId, CommandStatus, count]}
     */
    @Query("SELECT c.messageId, c.status, COUNT(c) FROM Command c "
            + "WHERE c.messageId IN :messageIds GROUP BY c.messageId, c.status")
    List<Object[]> countByStatusForMessages(@Param("messageIds") Collection<String> messageIds);

    /** Доставки одной рассылки (детализация «кому показано») с пагинацией. */
    Page<Command> findByMessageIdOrderByDeviceIdAsc(String messageId, Pageable pageable);

    /** Привязка команд к рассылке (одна рассылка = много команд; колонка заполняется после создания). */
    @Modifying
    @Transactional
    @Query("UPDATE Command c SET c.messageId = :messageId WHERE c.id IN :ids")
    int assignMessageId(@Param("messageId") String messageId, @Param("ids") Collection<String> ids);

    /**
     * Отмена недоставленных: {@code PENDING} → {@code EXPIRED}.
     *
     * <p>Меняются только ещё не выданные команды: то, что устройство уже забрало (SENT/DELIVERED/
     * COMPLETED), отозвать нельзя — сообщение у человека, и панель обязана говорить об этом честно.
     */
    @Modifying
    @Transactional
    @Query("UPDATE Command c SET c.status = :expired WHERE c.messageId = :messageId AND c.status = :pending")
    int cancelPendingByMessageId(@Param("messageId") String messageId,
                                 @Param("pending") Command.CommandStatus pending,
                                 @Param("expired") Command.CommandStatus expired);

    /**
     * Ретеншен: удаление <b>терминальных</b> команд старше границы.
     *
     * <p>Таблица {@code commands} не ротировалась вовсе (джоб не было) и растёт от каждой рассылки:
     * на 20 000 устройств одна отправка добавляет 20 000 строк. Незавершённые команды
     * ({@code PENDING}) не удаляются — они ещё ждут устройства.
     */
    @Modifying
    @Transactional
    @Query("DELETE FROM Command c WHERE c.createdAt < :cutoff AND c.status IN :statuses")
    int deleteTerminalOlderThan(@Param("cutoff") LocalDateTime cutoff,
                                @Param("statuses") Collection<Command.CommandStatus> statuses);

    /**
     * Аналитика (G13): команды по бакетам времени создания (всего и с ошибкой).
     *
     * <p>Native-запрос: {@code date_trunc}/{@code to_char} недоступны в JPQL. Ошибкой
     * считается статус {@code FAILED} (терминальный сбой выполнения на устройстве).
     */
    @Query(value = """
            SELECT to_char(date_trunc(:unit, created_at), :pattern) AS bucket,
                   COUNT(*) AS total,
                   COUNT(*) FILTER (WHERE status = 'FAILED') AS failed
            FROM commands
            WHERE created_at >= :from AND created_at < :to
            GROUP BY 1 ORDER BY 1
            """, nativeQuery = true)
    List<Object[]> countCommandsByBucket(@Param("from") LocalDateTime from,
                                         @Param("to") LocalDateTime to,
                                         @Param("unit") String unit,
                                         @Param("pattern") String pattern);
}
