package com.qmdm.service.geofence;

import com.qmdm.model.Alert;
import com.qmdm.model.Geofence;

/**
 * Решение о создании оповещения на пересечении границы геозоны.
 *
 * <p><b>Почему отдельный результат, а не {@code Alert}.</b> Оценка геозон — чистая
 * логика (тестируется без БД): она отвечает на вопрос «произошёл ли переход?»,
 * но не пишет в базу и не знает про каналы доставки. Сервис уведомлений превращает
 * решение в запись {@code alerts} и рассылку.
 *
 * @param alert          оповещение для сохранения (без {@code id})
 * @param newInsideState новое состояние «внутри/снаружи» — его нужно запомнить,
 *                       чтобы следующий замер не породил повторное оповещение
 */
public record GeofenceTransition(Alert alert, boolean newInsideState) {

    /** Переход «снаружи → внутрь». */
    public static GeofenceTransition enter(Geofence geofence, String deviceId, double lat, double lon, Long ts) {
        Alert alert = new Alert();
        alert.setType(Alert.TYPE_GEOFENCE_ENTER);
        alert.setSeverity(Alert.SEVERITY_INFO);
        alert.setGeofenceId(geofence.getId());
        alert.setGeofenceName(geofence.getName());
        alert.setDeviceId(deviceId);
        alert.setMessage("Устройство вошло в зону «" + geofence.getName() + "»");
        alert.setLat(lat);
        alert.setLon(lon);
        alert.setTs(ts);
        return new GeofenceTransition(alert, true);
    }

    /** Переход «внутри → наружу» — важность выше: выход из разрешённой зоны это нарушение. */
    public static GeofenceTransition exit(Geofence geofence, String deviceId, double lat, double lon, Long ts) {
        Alert alert = new Alert();
        alert.setType(Alert.TYPE_GEOFENCE_EXIT);
        alert.setSeverity(Alert.SEVERITY_WARNING);
        alert.setGeofenceId(geofence.getId());
        alert.setGeofenceName(geofence.getName());
        alert.setDeviceId(deviceId);
        alert.setMessage("Устройство вышло из зоны «" + geofence.getName() + "»");
        alert.setLat(lat);
        alert.setLon(lon);
        alert.setTs(ts);
        return new GeofenceTransition(alert, false);
    }
}
