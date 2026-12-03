package com.qmdm.job;

import com.qmdm.dto.license.LicenseStatusDto;
import com.qmdm.license.LicenseService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Периодическая перепроверка лицензии.
 *
 * <p><b>Зачем.</b> Подпись лицензии проверяется не только на старте: файл могли подменить,
 * а статус — «протухнуть». Раз в интервал ({@code qmdm.license.recheck-interval-ms}, по умолчанию
 * раз в час) лицензия перечитывается и проверяется заново. Это делает правку лицензии в обход
 * (без валидной подписи) заметной и недолговечной.
 *
 * <p>Метрики состояния публикует {@code MetricsGaugeJob}; здесь — обновление кэша и лог.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LicenseRecheckJob {

    private final LicenseService licenseService;

    @Scheduled(fixedRateString = "${qmdm.license.recheck-interval-ms:3600000}")
    public void recheck() {
        try {
            LicenseStatusDto status = licenseService.refresh();
            log.info("License recheck: state={}, used={}, limit={}, blocking={}",
                    status.getState(), status.getUsed(), status.getLimit(), status.isBlocking());
        } catch (Exception e) {
            // Лицензия — не должна ронять планировщик.
            log.debug("License recheck failed: {}", e.getMessage());
        }
    }
}
