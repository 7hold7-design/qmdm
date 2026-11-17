package com.qmdm.repository;

import com.qmdm.model.DeviceArtifact;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface DeviceArtifactRepository extends JpaRepository<DeviceArtifact, Long> {

    /** Артефакты устройства (новейшие первыми) — вкладка «Артефакты» в карточке. */
    List<DeviceArtifact> findByDeviceIdOrderByCreatedAtDesc(String deviceId);

    /**
     * Поиск по хешу токена выгрузки. Хеш сравнивается в БД (индекс), а итоговое
     * сравнение всё равно выполняется constant-time в сервисе: индекс ускоряет
     * поиск, но не заменяет защиту от timing-атак ({@code 04-security-mdm.md} §5.4).
     */
    Optional<DeviceArtifact> findByUploadTokenHash(String uploadTokenHash);

    /**
     * Что можно удалить ретеншеном: только УЖЕ ПОЛУЧЕННЫЕ артефакты. Запись в статусе
     * {@code PENDING} не удаляем — иначе «срок хранения» мог бы уничтожить запрос,
     * на который устройство ещё не ответило (потеряли бы и запрос, и след запроса).
     */
    List<DeviceArtifact> findByStatusAndCreatedAtBefore(String status, LocalDateTime cutoff);

    /**
     * Запись, созданная панелью при отправке команды (администратор уже нажал кнопку).
     * Нужна, чтобы {@code declare} не создавал вторую строку на ту же команду: устройство
     * получает токен для существующего запроса, и автор запроса (логин) сохраняется.
     */
    Optional<DeviceArtifact> findFirstByDeviceIdAndCommandIdAndStatusOrderByIdDesc(
            String deviceId, String commandId, String status);

    /** Каскад при удалении устройства: без устройства артефакты недостижимы и бессмысленны. */
    @Modifying
    @Transactional
    @Query("DELETE FROM DeviceArtifact a WHERE a.deviceId = :deviceId")
    int deleteByDeviceId(@Param("deviceId") String deviceId);
}
