package com.qmdm.service;

import com.qmdm.dto.certificate.CertificateDto;
import com.qmdm.dto.certificate.CertificateUploadRequest;
import com.qmdm.dto.hmdm.CaCertificate;
import com.qmdm.model.ManagedCertificate;
import com.qmdm.repository.ConfigurationCertificateRepository;
import com.qmdm.repository.ManagedCertificateRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Публичные CA-сертификаты (G9): загрузка, реестр, раздача устройствам.
 *
 * <p><b>Недоверенный ввод.</b> Содержимое сертификата разбирается как X.509
 * ({@code CertificateFactory}); всё, что не удалось разобрать, отвергается с {@code 400}.
 * Метаданные (subject/issuer/serial/сроки) берутся <b>из самого сертификата</b>, а не из
 * тела запроса — иначе UI показывал бы недостоверные данные ({@code 04-security-mdm.md} §2).
 *
 * <p><b>Секретов не содержит.</b> Хранится только публичная часть. Приватный ключ
 * сертификата (или строка {@code PRIVATE KEY} в PEM) отвергается явно — иначе секрет
 * оказался бы в БД панели.
 *
 * <p>{@code sha256} служит дедупликации (одинаковый CA не заводится дважды) и проверке
 * целостности на устройстве.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CertificateService {

    /** Ограничение длины имени (совпадает с колонкой managed_certificates.name). */
    private static final int MAX_NAME_LENGTH = 255;

    private final ManagedCertificateRepository certificateRepository;
    private final ConfigurationCertificateRepository configurationCertificateRepository;

    // ================= Чтение =================

    @Transactional(readOnly = true)
    public List<CertificateDto> findAll() {
        return certificateRepository.findAll().stream()
                .map(this::toDto)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public CertificateDto findById(Long id) {
        ManagedCertificate cert = certificateRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Сертификат не найден"));
        return toDto(cert);
    }

    /**
     * Сертификаты, привязанные к конфигурации, в формате для устройства.
     * Если конфигурация не задана — пустой список (устройство ничего не получает).
     */
    @Transactional(readOnly = true)
    public List<CaCertificate> findByConfiguration(String configurationId) {
        if (configurationId == null || configurationId.isBlank()) {
            return List.of();
        }
        return certificateRepository.findByConfigurationId(configurationId).stream()
                .map(this::toCaCertificate)
                .collect(Collectors.toList());
    }

    // ================= Загрузка =================

    /**
     * Загружает публичный CA. Дубликат (по {@code sha256}) не создаётся повторно —
     * возвращается существующая запись (идемпотентность).
     */
    @Transactional
    public CertificateDto upload(CertificateUploadRequest request, String createdBy) {
        String pem = request.getPem() == null ? "" : request.getPem().trim();
        X509Certificate x509 = parseCertificate(pem);

        // Хеш считаем от НОРМАЛИЗОВАННОЙ PEM-строки (trim), а не от DER: устройство получает
        // именно PEM и должно вычислить тот же хеш для проверки целостности. DER-кодирование
        // дало бы другое значение, и проверка на устройстве всегда падала бы.
        String sha256 = DigestUtils.sha256Hex(pem.getBytes(StandardCharsets.UTF_8));

        ManagedCertificate existing = certificateRepository.findBySha256(sha256).orElse(null);
        if (existing != null) {
            log.info("Certificate already exists (sha256 match): id={}", existing.getId());
            return toDto(existing);
        }

        ManagedCertificate entity = new ManagedCertificate();
        entity.setName(resolveName(request.getName(), x509));
        entity.setSubject(truncate(x509.getSubjectX500Principal().getName(), 512));
        entity.setIssuer(truncate(x509.getIssuerX500Principal().getName(), 512));
        entity.setSerial(x509.getSerialNumber().toString(16));
        entity.setNotBefore(x509.getNotBefore().toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime());
        entity.setNotAfter(x509.getNotAfter().toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime());
        entity.setSha256(sha256);
        entity.setPem(pem);
        entity.setCreatedBy(createdBy);

        ManagedCertificate saved = certificateRepository.save(entity);
        log.info("Certificate uploaded: id={} subject={} expired={}",
                saved.getId(), saved.getSubject(), saved.isExpired());
        return toDto(saved);
    }

    @Transactional
    public void delete(Long id) {
        ManagedCertificate cert = certificateRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Сертификат не найден"));
        // Привязки снимаются каскадом (FK ON DELETE CASCADE), но удаляем явно — не полагаемся на БД.
        configurationCertificateRepository.deleteByCertificateId(id);
        certificateRepository.delete(cert);
        log.info("Certificate deleted: id={} name={}", id, cert.getName());
    }

    // ================= Парсинг и валидация =================

    /**
     * Разбирает PEM как X.509.
     *
     * <p>Явно отвергает приватный ключ: строка {@code PRIVATE KEY} в теле означает, что
     * администратор пытается передать секрет через панель — это запрещено
     * ({@code 04-security-mdm.md} §1).
     */
    private X509Certificate parseCertificate(String pem) {
        if (pem.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Пустое содержимое сертификата");
        }
        if (pem.contains("PRIVATE KEY")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Приватный ключ через панель не передаётся — загрузите только публичный сертификат (CA)");
        }
        try {
            CertificateFactory factory = CertificateFactory.getInstance("X.509");
            Object parsed = factory.generateCertificate(
                    new ByteArrayInputStream(pem.getBytes(StandardCharsets.UTF_8)));
            if (!(parsed instanceof X509Certificate x509)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Не удалось разобрать X.509-сертификат");
            }
            return x509;
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Rejected invalid certificate upload: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Некорректный сертификат: ожидается X.509 в формате PEM");
        }
    }

    /** Имя: нормализованное из запроса, иначе — subject сертификата. */
    private String resolveName(String requestedName, X509Certificate x509) {
        String name = requestedName == null ? "" : requestedName.trim();
        if (name.isEmpty()) {
            name = x509.getSubjectX500Principal().getName();
        }
        return truncate(name, MAX_NAME_LENGTH);
    }

    private static String truncate(String value, int max) {
        if (value == null) return null;
        return value.length() > max ? value.substring(0, max) : value;
    }

    // ================= Маппинг =================

    private CertificateDto toDto(ManagedCertificate e) {
        CertificateDto dto = new CertificateDto();
        dto.setId(e.getId());
        dto.setName(e.getName());
        dto.setSubject(e.getSubject());
        dto.setIssuer(e.getIssuer());
        dto.setSerial(e.getSerial());
        dto.setNotBefore(e.getNotBefore());
        dto.setNotAfter(e.getNotAfter());
        dto.setSha256(e.getSha256());
        dto.setExpired(e.isExpired());
        dto.setCreatedBy(e.getCreatedBy());
        dto.setCreatedAt(e.getCreatedAt());
        dto.setUsedByConfigurations((int) configurationCertificateRepository.countByCertificateId(e.getId()));
        return dto;
    }

    private CaCertificate toCaCertificate(ManagedCertificate e) {
        CaCertificate dto = new CaCertificate();
        dto.setName(e.getName());
        dto.setSha256(e.getSha256());
        dto.setPem(e.getPem());
        return dto;
    }
}

