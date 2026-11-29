package com.qmdm.service.matching;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * Результат привязки трека к дорогам (map matching).
 *
 * <p><b>Модель — «непрерывные участки» (runs).</b> Движок OSRM при {@code gaps=split}
 * возвращает несколько привязок: точка вне дорожной сети разрывает маршрут. Это ровно
 * то, что нужно показывать честно: привязанные участки — сплошной линией, а места, где
 * данных или дорог нет, — отдельно (панель рисует их штрихом по исходному треку).
 */
@Data
public class MatchedTrack {

    /** Привязанные непрерывные участки, в порядке следования. */
    private List<MatchedRun> runs = new ArrayList<>();

    /** Сколько точек трека удалось привязать к дорогам. */
    private int matchedPoints;

    /** Сколько точек было отправлено на привязку. */
    private int totalPoints;

    /**
     * Уверенность привязки (0..1) — минимум по участкам: слабейшее звено определяет,
     * можно ли доверять линии целиком. Панель показывает её администратору.
     */
    private double confidence;

    /** Есть ли что рисовать. */
    public boolean hasRuns() {
        return runs != null && !runs.isEmpty();
    }
}
