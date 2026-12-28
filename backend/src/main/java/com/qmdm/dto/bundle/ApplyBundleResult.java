package com.qmdm.dto.bundle;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/** Результат применения пакета к конфигурациям. */
@Data
public class ApplyBundleResult {

    private String bundleId;
    private String bundleName;
    private String strategy;

    /** Число затронутых конфигураций. */
    private int configurations;

    /** Добавлено/переопределено приложений (суммарно по всем конфигурациям). */
    private int added;

    /** Удалено приложений (только для стратегии REPLACE). */
    private int removed;

    /** Пропущено (например, приложение уже было с теми же настройками). */
    private int skipped;

    /** Имена затронутых конфигураций (человекочитаемо для панели/аудита). */
    private List<String> configurationNames = new ArrayList<>();
}
