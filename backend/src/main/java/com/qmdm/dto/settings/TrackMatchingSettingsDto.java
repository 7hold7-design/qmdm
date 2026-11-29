package com.qmdm.dto.settings;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * Настройки привязки трека к дорогам (map matching) — раздел «Настройки».
 *
 * <p><b>Что здесь несекретно и почему.</b> Включатель, профиль движения, радиус
 * привязки и допуск сглаживания — это параметры представления, они меняются из панели
 * без пересборки образа. Адреса движка OSRM ({@code QMDM_OSRM_CAR_URL}/{@code ..._FOOT_URL})
 * задаются <b>только окружением</b>: это конфигурация контура, а не пользовательский
 * параметр ({@code 04-security-mdm.md} §4).
 *
 * <p>Привязка <b>выключена по умолчанию</b>: исходный трек — источник истины,
 * привязка — подсказка. Панель показывает переключатель активным только когда движок
 * действительно настроен ({@code engineConfigured}).
 *
 * <p>Все поля — обёртки: частичное обновление (как у остальных настроек) означает
 * «поле не задано — оставить как есть».
 */
@Data
public class TrackMatchingSettingsDto {

    /** Включена ли привязка трека к дорогам. */
    private Boolean enabled;

    /** Профиль движения: {@code driving} (по умолчанию) или {@code walking}. */
    @Pattern(regexp = "driving|walking", message = "profile: допустимо driving или walking")
    private String profile;

    /** Радиус поиска дороги для точки, метры: больше — «притянет» дальше, но ошибётся. */
    @Min(value = 5, message = "maxRadiusM: минимум 5")
    @Max(value = 500, message = "maxRadiusM: максимум 500")
    private Integer maxRadiusM;

    /** Допуск упрощения привязанной линии, метры ({@code 0} — не упрощать). */
    @Min(value = 0, message = "simplifyToleranceM: минимум 0")
    @Max(value = 100, message = "simplifyToleranceM: максимум 100")
    private Integer simplifyToleranceM;

    /**
     * Движок настроен в окружении (адреса заданы). Только чтение: вычисляется сервером,
     * выставленное клиентом значение игнорируется.
     */
    private Boolean engineConfigured;
}
