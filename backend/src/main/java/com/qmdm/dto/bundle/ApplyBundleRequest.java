package com.qmdm.dto.bundle;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * Применение пакета к конфигурациям.
 *
 * <p>Стратегия: {@code ADD} — добавить/переопределить элементы пакета, не трогая прочие
 * приложения конфигурации; {@code REPLACE} — сначала удалить все текущие приложения
 * конфигурации, затем записать состав пакета (полная замена состава).
 */
@Data
public class ApplyBundleRequest {

    public static final int MAX_CONFIGURATIONS = 200;

    @NotEmpty(message = "Не выбрана ни одна конфигурация")
    @Size(max = MAX_CONFIGURATIONS, message = "Не более " + MAX_CONFIGURATIONS + " конфигураций за раз")
    private List<String> configurationIds = new ArrayList<>();

    @Pattern(regexp = "ADD|REPLACE", message = "Стратегия должна быть ADD или REPLACE")
    private String strategy = "ADD";
}
