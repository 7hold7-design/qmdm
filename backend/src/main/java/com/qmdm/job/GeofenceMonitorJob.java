package com.qmdm.job;

import com.qmdm.service.GeofenceMonitorService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Страховочный монитор геозон (B2).
 *
 * <p><b>Зачем джоб, если оценка уже идёт при приёме координат.</b> Основной путь —
 * точка пришла, зона проверена. Но политика зон может измениться, пока устройство
 * молчит (offline, зона создана после последней выгрузки), а состояние «внутри/снаружи»
 * остаётся от прежней границы. Сравнение последней сохранённой точки с текущими зонами
 * закрывает этот разрыв.
 *
 * <p>Интервал — 15 минут: геозона не требует секундной точности, а проход по парку
 * должен быть дешёвым относительно основного трафика координат.
 *
 * <p><b>Секретов не пишет</b> — только число созданных оповещений
 * ({@code 04-security-mdm.md} §7).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GeofenceMonitorJob {

    private final GeofenceMonitorService monitorService;

    /** Каждые 15 минут (0, 15, 30, 45 мин). */
    @Scheduled(cron = "0 */15 * * * *")
    public void monitorGeofences() {
        try {
            int created = monitorService.evaluateAll();
            if (created > 0) {
                log.info("Geofence monitor job: {} alert(s) created", created);
            }
        } catch (Exception ex) {
            // Джоб не должен «умирать» от единичного сбоя — следующая попытка через 15 минут.
            log.warn("Geofence monitor job failed: {}", ex.getMessage());
        }
    }
}
