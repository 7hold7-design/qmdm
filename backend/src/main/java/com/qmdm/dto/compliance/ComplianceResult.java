package com.qmdm.dto.compliance;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Результат оценки соответствия устройства требованиям политики.
 *
 * <p>Возвращается {@code ComplianceEvaluator} и сохраняется в {@code devices}
 * (денормализация: фильтр/сортировка списка устройств не требует пересчёта).
 *
 * <p>{@code violationsEmpty()} — удобство вызовов: пустой список кодируется
 * в БД как {@code null} (колонка {@code compliance_violations}).
 */
@Data
@AllArgsConstructor
public class ComplianceResult {

    /** {@code OK} | {@code VIOLATION} | {@code UNKNOWN}. */
    private String status;

    /** Коды нарушений (см. {@link ComplianceEvaluator} константы). Пустой — если их нет. */
    private List<String> violations;

    /** Момент оценки. */
    private LocalDateTime checkedAt;

    /** Коды нарушений строкой через запятую ({@code null}, если нарушений нет). */
    public String violationsAsString() {
        return violations == null || violations.isEmpty()
                ? null
                : String.join(",", violations);
    }
}
