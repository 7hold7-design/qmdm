package com.qmdm.service.matching;

import com.qmdm.model.DeviceLocation;

import java.util.List;
import java.util.Optional;

/**
 * Привязка трека к дорогам (map matching).
 *
 * <p><b>Контракт отказоустойчивости.</b> Реализация обязана быть fail-soft: недоступность
 * движка, ошибка формата или отсутствие привязки — это {@link Optional#empty()} и
 * предупреждение в лог, а не исключение. Панель в этом случае рисует исходный трек, и
 * администратор видит данные, а не «ошибку 500» (см. {@code 03-api-contracts.md} D16a).
 *
 * <p>Реализация также не должна ничего менять в исходных данных: привязка — это
 * <b>представление</b>, источник истины остаётся в {@code device_locations}.
 */
public interface MapMatchingService {

    /**
     * Привязывает точки трека к дорожной сети.
     *
     * @param points    точки трека в порядке возрастания {@code ts} (минимум две)
     * @param profile   профиль движения ({@code driving}/{@code walking})
     * @param maxRadiusM максимальное расстояние от точки до дороги, метры
     * @return привязанные участки либо {@link Optional#empty()}, если привязка невозможна
     */
    Optional<MatchedTrack> match(List<DeviceLocation> points, String profile, int maxRadiusM);
}
