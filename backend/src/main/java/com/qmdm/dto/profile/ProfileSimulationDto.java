package com.qmdm.dto.profile;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * Результат «симулятора»: эффективные настройки и коллекции <b>без изменения данных</b>.
 *
 * <p>Считается тем же резолвером и тем же слиянием коллекций, что и выдача конфигурации устройству,
 * поэтому расхождение с реальным результатом исключено конструктивно.
 */
@Data
public class ProfileSimulationDto {

    /** Профили, участвовавшие в расчёте, в порядке применения. */
    private List<ProfileAssignmentDto> profiles = new ArrayList<>();

    /** Эффективные значения полей (значение, было, источник). */
    private List<EffectiveSettingDto> settings = new ArrayList<>();

    /** Коллекции: вид, стратегия, число элементов и профиль-источник. */
    private List<Collection> collections = new ArrayList<>();

    /** Описание применённой коллекции (сводно, без самих элементов). */
    @Data
    public static class Collection {
        private String kind;
        private String label;
        private String strategy;
        private int count;
        private String profileId;
        private String profileName;
    }
}
