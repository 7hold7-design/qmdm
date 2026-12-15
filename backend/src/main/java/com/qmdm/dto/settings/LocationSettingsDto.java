package com.qmdm.dto.settings;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * Настройки геолокации/трека — раздел «Настройки → Геолокация и трек».
 *
 * <p>Несекретные параметры, меняются из панели без пересборки:
 * <ul>
 *   <li>{@code maxPlausibleSpeedMps} — порог серверного «скоростного» фильтра трека (отброс
 *       точек-«телепортов»); {@code 0} — фильтр отключён;</li>
 *   <li>{@code maxAccuracyM} — порог точности фикса для <b>клиента</b>: точки грубее этого
 *       значения устройство не ставит в очередь и не отправляет; {@code 0} — не фильтровать.
 *       Передаётся устройству в {@code ServerConfig}.</li>
 * </ul>
 *
 * <p>Все поля — обёртки: частичное обновление («поле не задано — оставить как есть»).
 */
@Data
public class LocationSettingsDto {

    /** Порог «нереальной» средней скорости между точками трека, м/с (0 — фильтр отключён). */
    @Min(value = 0, message = "maxPlausibleSpeedMps: минимум 0")
    @Max(value = 300, message = "maxPlausibleSpeedMps: максимум 300")
    private Integer maxPlausibleSpeedMps;

    /** Порог точности фикса на устройстве, метры (0 — не фильтровать). */
    @Min(value = 0, message = "maxAccuracyM: минимум 0")
    @Max(value = 10000, message = "maxAccuracyM: максимум 10000")
    private Integer maxAccuracyM;

    /**
     * Интервал запроса фиксов у провайдеров на устройстве, секунды. Меньше — плотнее трек,
     * но выше расход батареи. Передаётся устройству в {@code ServerConfig}.
     */
    @Min(value = 5, message = "locationIntervalSec: минимум 5")
    @Max(value = 600, message = "locationIntervalSec: максимум 600")
    private Integer locationIntervalSec;

    /**
     * Минимальное смещение между фиксами на устройстве, метры ({@code 0} — без ограничения).
     * Отсекает дубли, когда устройство стоит на месте. Передаётся устройству в {@code ServerConfig}.
     */
    @Min(value = 0, message = "locationMinDistanceM: минимум 0")
    @Max(value = 1000, message = "locationMinDistanceM: максимум 1000")
    private Integer locationMinDistanceM;

    /**
     * Использовать <b>только</b> GPS-провайдер (без сетевого/Wi-Fi). Для киосков без интернета:
     * сетевые фиксы бесполезны и лишь засоряют трек. Передаётся устройству в {@code ServerConfig}.
     */
    private Boolean gpsOnly;

    /**
     * Порог отброса одиночных «выбросов» трека (на сервере, <b>только отображение</b>), метры;
     * {@code 0} — фильтр отключён. Точка отбрасывается, если обе её «ножки» длиннее порога,
     * а соседние точки взаимно ближе порога (изолированный «язык» GPS).
     */
    @Min(value = 0, message = "trackSpikeMinDeviationM: минимум 0")
    @Max(value = 5000, message = "trackSpikeMinDeviationM: максимум 5000")
    private Integer trackSpikeMinDeviationM;

    /**
     * Порог робастного фильтра выбросов по <b>локальной медианной базовой линии</b>
     * (на сервере, только отображение), метры; {@code 0} — фильтр отключён. Точка отбрасывается,
     * если она отошла от медианы окна больше порога <b>и</b> больше 1.5× размаха окна
     * (ловит «самосогласованные» многоточечные выбросы, которые не ловят скоростной и spike-фильтры).
     */
    @Min(value = 0, message = "trackMedianOutlierM: минимум 0")
    @Max(value = 5000, message = "trackMedianOutlierM: максимум 5000")
    private Integer trackMedianOutlierM;

    /**
     * Порог точности фикса для <b>отображения</b> трека (на сервере), метры; {@code 0} — фильтр
     * отключён. Точка с {@code accuracy} хуже порога не показывается на карте (грубый фикс —
     * частый источник «выбросов» трека); сырые точки в БД сохраняются. Первая и последняя точки
     * периода сохраняются всегда.
     */
    @Min(value = 0, message = "trackMaxAccuracyM: минимум 0")
    @Max(value = 1000, message = "trackMaxAccuracyM: максимум 1000")
    private Integer trackMaxAccuracyM;

    /**
     * Заморозка позиции при подтверждённом покое на устройстве (по акселерометру). Пока устройство
     * стоит, новые фиксы не ставятся в очередь — координата не «дрожит» ({@code null} → прежнее
     * поведение, но с 2026-12-13 дефолт для нового контура — {@code true}). Передаётся устройству
     * в {@code ServerConfig.locationFreezeWhenStill}.
     */
    private Boolean locationFreezeWhenStill;

    /**
     * Сколько секунд покой должен подтверждаться, прежде чем включится заморозка. Передаётся
     * устройству в {@code ServerConfig.locationStillnessSeconds}.
     */
    @Min(value = 10, message = "locationStillnessSeconds: минимум 10")
    @Max(value = 600, message = "locationStillnessSeconds: максимум 600")
    private Integer locationStillnessSeconds;

    /**
     * Уровень α–β сглаживания трека <b>для отображения</b> (на сервере): 0 — выключено,
     * 1 — слабое, 2 — среднее, 3 — сильное. Сырые точки в {@code device_locations} не меняются.
     */
    @Min(value = 0, message = "trackSmoothLevel: минимум 0")
    @Max(value = 3, message = "trackSmoothLevel: максимум 3")
    private Integer trackSmoothLevel;

    /**
     * Использовать SUPL-сервер, достижимый в закрытой сети (A-GPS без интернета). Значение —
     * политика, <b>не секрет</b>. Передаётся устройству в {@code ServerConfig.suplEnabled};
     * клиент применяет {@code Settings.Global.supl_host/supl_port} только при {@code true}.
     */
    private Boolean suplEnabled;

    /**
     * Хост SUPL-релея (IPv4 или hostname) либо {@code null}. Пустая строка = настройка не задана.
     * Передаётся устройству в {@code ServerConfig.suplHost}.
     */
    @Size(max = 253, message = "suplHost: максимум 253 символа")
    @Pattern(regexp = "^$|^[A-Za-z0-9]([A-Za-z0-9\\-]{0,62})?(\\.[A-Za-z0-9]([A-Za-z0-9\\-]{0,62})?)*$",
            message = "suplHost: недопустимый формат хоста")
    private String suplHost;

    /**
     * Порт SUPL-релея ({@code 1..65535}). По умолчанию 7275 (plain SUPL). Передаётся устройству
     * в {@code ServerConfig.suplPort}.
     */
    @Min(value = 1, message = "suplPort: минимум 1")
    @Max(value = 65535, message = "suplPort: максимум 65535")
    private Integer suplPort;
}
