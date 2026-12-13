package com.qmdm.service.location;

import com.qmdm.model.DeviceLocation;

import java.util.ArrayList;
import java.util.List;

/**
 * α–β сглаживание трека (на сервере, <b>только отображение</b>).
 *
 * <p><b>Зачем.</b> Даже после отсева выбросов (скорость/spike/медиана/точность) линия трека
 * остаётся «дрожащей»: фиксы GPS шумят в пределах своей погрешности. α–β (alpha-beta) фильтр
 * сглаживает линию, сохраняя форму маршрута, и <b>не меняет</b> сырые точки в БД
 * ({@code device_locations}) — это представление, как и остальные фильтры трека.
 *
 * <p><b>Правила.</b> Первая и последняя точки каждого непрерывного участка сохраняются как есть;
 * сглаживание <b>не переходит через разрыв</b> (участок рвётся при {@code dt > 10 мин} или
 * неправдоподобной скорости) — иначе «путь» был бы нарисован через провал в данных.
 *
 * <p>Уровни: 0 — выключено, 1 (α=0.50, β=0.15), 2 (α=0.35, β=0.10), 3 (α=0.20, β=0.05).
 * Чистая логика без Spring/БД — покрыта тестом {@code TrackSmoothingFilterTest}.
 */
public final class TrackSmoothingFilter {

    /** Разрыв участка: между точками прошло больше времени. */
    private static final long MAX_RUN_GAP_MS = 10 * 60 * 1000L;
    /** Разрыв участка: скорость перехода неправдоподобна (м/с) — путь неизвестен. */
    private static final double IMPLAUSIBLE_SPEED_MPS = 60d;

    private TrackSmoothingFilter() {
        // Утилитарный класс — только статические методы.
    }

    /**
     * Сглаживает трек α–β фильтром.
     *
     * @param points точки трека по возрастанию {@code ts}
     * @param level  уровень сглаживания (0 — выключено)
     * @return сглаженный список (тот же порядок и размер); при {@code level <= 0} — исходный список
     */
    public static List<DeviceLocation> smooth(List<DeviceLocation> points, int level) {
        if (points == null || points.isEmpty()) {
            return points == null ? List.of() : points;
        }
        if (level <= 0 || points.size() < 3) {
            return points;
        }
        double[] ab = coefficients(level);
        List<DeviceLocation> result = new ArrayList<>(points.size());
        int start = 0;
        while (start < points.size()) {
            int end = start;
            while (end + 1 < points.size() && sameRun(points.get(end), points.get(end + 1))) {
                end++;
            }
            smoothRun(points, start, end, ab[0], ab[1], result);
            start = end + 1;
        }
        return result;
    }

    private static void smoothRun(List<DeviceLocation> points, int start, int end,
                                  double alpha, double beta, List<DeviceLocation> out) {
        if (end - start + 1 < 3) {
            for (int i = start; i <= end; i++) {
                out.add(points.get(i));
            }
            return;
        }
        out.add(points.get(start)); // первая точка участка — как есть
        double lat = points.get(start).getLat();
        double lon = points.get(start).getLon();
        long prevTs = points.get(start).getTs();
        double vLat = 0d;
        double vLon = 0d;
        for (int i = start + 1; i <= end - 1; i++) {
            DeviceLocation point = points.get(i);
            double dt = (point.getTs() - prevTs) / 1000d;
            if (dt <= 0d) {
                out.add(point);
                prevTs = point.getTs();
                continue;
            }
            double predictedLat = lat + vLat * dt;
            double predictedLon = lon + vLon * dt;
            double residualLat = point.getLat() - predictedLat;
            double residualLon = point.getLon() - predictedLon;
            lat = predictedLat + alpha * residualLat;
            lon = predictedLon + alpha * residualLon;
            vLat = vLat + beta * residualLat / dt;
            vLon = vLon + beta * residualLon / dt;
            out.add(copyWith(point, lat, lon));
            prevTs = point.getTs();
        }
        out.add(points.get(end)); // последняя точка участка — как есть
    }

    /** Копия точки с новыми координатами (сырые сущности не мутируем). */
    private static DeviceLocation copyWith(DeviceLocation source, double lat, double lon) {
        DeviceLocation copy = new DeviceLocation();
        copy.setId(source.getId());
        copy.setDeviceId(source.getDeviceId());
        copy.setTs(source.getTs());
        copy.setAccuracy(source.getAccuracy());
        copy.setSpeed(source.getSpeed());
        copy.setBearing(source.getBearing());
        copy.setReceivedAt(source.getReceivedAt());
        copy.setLat(lat);
        copy.setLon(lon);
        return copy;
    }

    /** Можно ли рассматривать две соседние точки как один непрерывный участок. */
    private static boolean sameRun(DeviceLocation a, DeviceLocation b) {
        long dtMs = b.getTs() - a.getTs();
        if (dtMs <= 0 || dtMs > MAX_RUN_GAP_MS) {
            return false;
        }
        double speed = haversine(a.getLat(), a.getLon(), b.getLat(), b.getLon()) / (dtMs / 1000d);
        return speed <= IMPLAUSIBLE_SPEED_MPS;
    }

    private static double haversine(double lat1, double lon1, double lat2, double lon2) {
        double radius = 6_371_000d;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double h = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * radius * Math.asin(Math.min(1d, Math.sqrt(h)));
    }

    private static double[] coefficients(int level) {
        switch (level) {
            case 1:
                return new double[]{0.50d, 0.15d};
            case 2:
                return new double[]{0.35d, 0.10d};
            case 3:
                return new double[]{0.20d, 0.05d};
            default:
                return new double[]{1d, 0d};
        }
    }
}
