package com.qmdm.controller;

import com.qmdm.dto.certificate.CertificateDto;
import com.qmdm.dto.certificate.CertificateUploadRequest;
import com.qmdm.service.AuditService;
import com.qmdm.service.CertificateService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Публичные CA-сертификаты (G9): CRUD из панели.
 *
 * <p><b>Права.</b> Просмотр реестра — все роли ({@code device:read}); загрузка и удаление —
 * <b>только {@code ROLE_ADMIN}</b>: CA-сертификат — это доверие для всего парка
 * (подмена корневого CA позволяет подменить трафик устройств), поэтому операция приравнена
 * к опасной ({@code 04-security-mdm.md} §3, §6.3). Правило доступа дублируется в
 * {@code SecurityConfig} по префиксу пути.
 *
 * <p><b>Аудит.</b> Загрузка ({@code UPLOAD}) и удаление ({@code DELETE}) фиксируются
 * ({@code 04-security-mdm.md} §7): состав доверенных CA обязан быть восстановим.
 * В {@code details} — только имя и subject сертификата (сам PEM — не секрет, но и не нужен в журнале).
 */
@Slf4j
@RestController
@RequestMapping("/api/certificates")
@RequiredArgsConstructor
public class CertificateController {

    private final CertificateService certificateService;
    private final AuditService auditService;

    @GetMapping
    @PreAuthorize("hasAuthority('device:read')")
    public List<CertificateDto> list() {
        return certificateService.findAll();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('device:read')")
    public CertificateDto get(@PathVariable Long id) {
        return certificateService.findById(id);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public CertificateDto upload(@Valid @RequestBody CertificateUploadRequest request,
                                 Authentication authentication) {
        String username = authentication != null ? authentication.getName() : null;
        CertificateDto dto = certificateService.upload(request, username);
        auditService.record(AuditService.ACTION_UPLOAD, AuditService.ENTITY_CERTIFICATE,
                String.valueOf(dto.getId()),
                Map.of("name", dto.getName() == null ? "" : dto.getName(),
                       "subject", dto.getSubject() == null ? "" : dto.getSubject()));
        return dto;
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        CertificateDto dto = certificateService.findById(id);
        certificateService.delete(id);
        auditService.record(AuditService.ACTION_DELETE, AuditService.ENTITY_CERTIFICATE,
                String.valueOf(id),
                Map.of("name", dto.getName() == null ? "" : dto.getName()));
        return ResponseEntity.noContent().build();
    }
}
