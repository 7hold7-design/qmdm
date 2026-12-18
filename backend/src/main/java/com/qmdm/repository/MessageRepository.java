package com.qmdm.repository;

import com.qmdm.model.Message;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Рассылки сообщений администратора (Этап 2): история и ретеншен.
 *
 * <p>Доставка по устройствам живёт в {@code commands} (колонка {@code message_id}), поэтому здесь
 * только сами рассылки — по одной записи на отправку.
 */
@Repository
public interface MessageRepository extends JpaRepository<Message, String> {

    /** История: свежие рассылки сверху. */
    Page<Message> findAllByOrderByCreatedAtDesc(Pageable pageable);

    /** Ретеншен: удаление рассылок старше границы (их команды удаляет {@code CommandRetentionJob}). */
    @Modifying
    @Transactional
    @Query("DELETE FROM Message m WHERE m.createdAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") LocalDateTime cutoff);
}
