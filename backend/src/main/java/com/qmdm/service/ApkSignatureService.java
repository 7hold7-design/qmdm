package com.qmdm.service;

import com.android.apksig.ApkVerifier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.File;
import java.security.MessageDigest;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.List;

/**
 * Вычисляет signature checksum подписи APK для QR-кода развертывания Android Enterprise.
 *
 * Значение = Base64(URL-safe, без padding) от SHA-256(DER-байты подписывающего X.509 сертификата).
 * Это значение подходит для {@code android.app.extra.PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM}.
 *
 * Для проверки подписи используется официальная библиотека Google apksig (v1/v2/v3/v3.1).
 */
@Service
@Slf4j
public class ApkSignatureService {

    /**
     * Считает signature checksum для APK-файла.
     *
     * @param apkFile локальный файл APK
     * @return checksum (Base64url без padding) или {@code null}, если подпись не удалось определить
     */
    public String computeSignatureChecksum(File apkFile) {
        if (apkFile == null || !apkFile.isFile()) {
            return null;
        }
        try {
            ApkVerifier.Result result = new ApkVerifier.Builder(apkFile).build().verify();

            X509Certificate signerCert = pickSignerCertificate(result);
            if (signerCert == null) {
                log.warn("No signer certificate found in APK {} (errors={})",
                        apkFile.getName(), result.getErrors());
                return null;
            }

            byte[] der = signerCert.getEncoded();
            byte[] sha256 = MessageDigest.getInstance("SHA-256").digest(der);
            // URL-safe base64 без padding — формат Android PROVISIONING_DEVICE_ADMIN_SIGNATURE_CHECKSUM
            String checksum = Base64.getUrlEncoder().withoutPadding().encodeToString(sha256);
            log.info("Computed signature checksum for {}: {}", apkFile.getName(), checksum);
            return checksum;
        } catch (Exception e) {
            log.warn("Failed to compute signature checksum for {}: {}", apkFile.getName(), e.getMessage());
            return null;
        }
    }

    /**
     * Выбирает сертификат подписи (leaf). Сначала — из getSignerCertificates(),
     * затем fallback по схемам подписи (для случаев, когда верификация сообщила об ошибках,
     * но сертификаты всё же доступны).
     */
    @SuppressWarnings("deprecation")
    private X509Certificate pickSignerCertificate(ApkVerifier.Result result) {
        if (result == null) {
            return null;
        }

        // 1. Основной путь: верификация успешна
        List<X509Certificate> signerCerts = result.getSignerCertificates();
        if (signerCerts != null && !signerCerts.isEmpty()) {
            return signerCerts.get(0);
        }

        // 2. Fallback: v3.1 / v3 / v2 / v1 по-схемные signer'ы
        try {
            List<ApkVerifier.Result.V3SchemeSignerInfo> v31 = result.getV31SchemeSigners();
            if (v31 != null && !v31.isEmpty()) {
                return v31.get(v31.size() - 1).getCertificate();
            }
        } catch (Exception ignored) {
            // нет v3.1
        }
        try {
            List<ApkVerifier.Result.V3SchemeSignerInfo> v3 = result.getV3SchemeSigners();
            if (v3 != null && !v3.isEmpty()) {
                return v3.get(v3.size() - 1).getCertificate();
            }
        } catch (Exception ignored) {
            // нет v3
        }
        try {
            List<ApkVerifier.Result.V2SchemeSignerInfo> v2 = result.getV2SchemeSigners();
            if (v2 != null && !v2.isEmpty()) {
                return v2.get(0).getCertificate();
            }
        } catch (Exception ignored) {
            // нет v2
        }
        try {
            List<ApkVerifier.Result.V1SchemeSignerInfo> v1 = result.getV1SchemeSigners();
            if (v1 != null && !v1.isEmpty()) {
                return v1.get(0).getCertificate();
            }
        } catch (Exception ignored) {
            // нет v1
        }
        return null;
    }
}
