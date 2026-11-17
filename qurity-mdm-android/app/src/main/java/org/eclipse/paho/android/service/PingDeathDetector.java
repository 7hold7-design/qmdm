package org.eclipse.paho.android.service;

import android.util.Log;

import kz.qurity.mdm.launcher.Const;

public class PingDeathDetector {
    private static PingDeathDetector instance;

    private long lastPingTimestamp = 0;

    private PingDeathDetector() {
    }

    public static PingDeathDetector getInstance() {
        if (instance == null) {
            instance = new PingDeathDetector();
        }
        return instance;
    }

    public void registerPing() {
        lastPingTimestamp = System.currentTimeMillis();
    }

    public boolean detectPingDeath() {
        Log.d(Const.LOG_TAG, "checkPingDeath(): last connect " + lastPingTimestamp + ", current time " + System.currentTimeMillis());
        // Сразу после старта процесса счётчик пингов ещё не заполнялся (0). В этом случае
        // "смерть ping" — ложное срабатывание (в логе: last connect 0), которое провоцирует
        // лишний реконнект MQTT. Считаем, что признаков смерти нет.
        if (lastPingTimestamp == 0) {
            return false;
        }
        return lastPingTimestamp < System.currentTimeMillis() - 1800000;
    }
}
