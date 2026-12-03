/*******************************************************************************
 * Copyright (c) 2014 IBM Corp.
 *
 * All rights reserved. This program and the accompanying materials
 * are made available under the terms of the Eclipse Public License v1.0
 * and Eclipse Distribution License v1.0 which accompany this distribution. 
 *
 * The Eclipse Public License is available at 
 *    http://www.eclipse.org/legal/epl-v10.html
 * and the Eclipse Distribution License is available at 
 *   http://www.eclipse.org/org/documents/edl-v10.php.
 *
 * Modified by Qurity MDM: Direct Boot support, ping scheduling (Alarm/Worker),
 * remote logging and other changes for Qurity MDM (see NOTICE).
 */
package org.eclipse.paho.android.service;

import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.PowerManager;
import android.os.PowerManager.WakeLock;
import android.util.Log;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.util.RemoteLogger;

import org.eclipse.paho.client.mqttv3.IMqttActionListener;
import org.eclipse.paho.client.mqttv3.IMqttToken;
import org.eclipse.paho.client.mqttv3.MqttPingSender;
import org.eclipse.paho.client.mqttv3.internal.ClientComms;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Default ping sender implementation on Android. It is based on AlarmManager.
 *
 * <p>This class implements the {@link MqttPingSender} pinger interface
 * allowing applications to send ping packet to server every keep alive interval.
 * </p>
 *
 * @see MqttPingSender
 */
class AlarmPingSender implements MqttPingSender {
	// Identifier for Intents, log messages, etc..
	private static final String TAG = "MqttAlarmPingSender";

	// TODO: Add log.
	private ClientComms comms;
	private MqttService service;
	private BroadcastReceiver alarmReceiver;
	private AlarmPingSender that;
	private PendingIntent pendingIntent;
	private volatile boolean hasStarted = false;

	public AlarmPingSender(MqttService service) {
		if (service == null) {
			throw new IllegalArgumentException(
					"Neither service nor client can be null.");
		}
		this.service = service;
		that = this;
	}

	@Override
	public void init(ClientComms comms) {
		this.comms = comms;
		this.alarmReceiver = new AlarmReceiver();
	}

	@Override
	public void start() {
		String action = MqttServiceConstants.PING_SENDER
				+ comms.getClient().getClientId();
		Log.d(TAG, "Register alarmreceiver to MqttService"+ action);
		service.registerReceiver(alarmReceiver, new IntentFilter(action));

		// FLAG_IMMUTABLE обязателен при targetSdk >= 31: без него PendingIntent.getBroadcast(...)
		// бросает IllegalArgumentException на Android 12+ — MQTT-пинг не запускался бы вовсе
		// (keepalive и push-канал). Patch Qurity MDM, см. FORK-NOTES.md.
		pendingIntent = PendingIntent.getBroadcast(service, 0, new Intent(
				action), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

		schedule(comms.getKeepAlive());
		hasStarted = true;
	}

	@Override
	public void stop() {

		Log.d(TAG, "Unregister alarmreceiver to MqttService"+comms.getClient().getClientId());
		if(hasStarted){
			if(pendingIntent != null){
				// Cancel Alarm.
				AlarmManager alarmManager = (AlarmManager) service.getSystemService(Service.ALARM_SERVICE);
				alarmManager.cancel(pendingIntent);
			}

			hasStarted = false;
			try{
				service.unregisterReceiver(alarmReceiver);
			}catch(IllegalArgumentException e){
				//Ignore unregister errors.			
			}
		}
	}

	@Override
	public void schedule(long delayInMilliseconds) {
			long nextAlarmInMilliseconds = System.currentTimeMillis()
				+ delayInMilliseconds;
		Log.d(TAG, "Schedule next alarm at " + nextAlarmInMilliseconds);
		AlarmManager alarmManager = (AlarmManager) service
				.getSystemService(Service.ALARM_SERVICE);

        if(Build.VERSION.SDK_INT >= 23){
			// In SDK 23 and above, dosing will prevent setExact, setExactAndAllowWhileIdle will force
			// the device to run this task whilst dosing.
			Log.d(TAG, "Alarm schedule using setExactAndAllowWhileIdle, next: " + delayInMilliseconds);
			try {
				alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextAlarmInMilliseconds,
						pendingIntent);
			} catch (SecurityException e) {
				// Patch Qurity MDM (см. FORK-NOTES.md): при targetSdk >= 31 без разрешения
				// SCHEDULE_EXACT_ALARM (или если оно отозвано на Android 13+) точный будильник
				// запрещён. Падать НЕЛЬЗЯ: метод вызывается из start(), а тот — внутри потока
				// подключения Paho (ClientComms.connect). Unchecked-исключение убивает поток,
				// токен не завершается, onSuccess/onFailure не приходят — MQTT «зависает»
				// навсегда, push-канал мёртв (дефект найден A/B-прогоном на RF8N90KMN9J, 2026-12-01).
				// Деградируем до неточного будильника: пинг реже, но соединение поднимается.
				Log.w(TAG, "Exact alarm denied (" + e.getMessage()
						+ "), falling back to setAndAllowWhileIdle");
				RemoteLogger.log(service, Const.LOG_WARN,
						"MQTT exact alarm denied, using inexact alarm (ping may be delayed)");
				try {
					alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextAlarmInMilliseconds,
							pendingIntent);
				} catch (Exception fallback) {
					Log.w(TAG, "setAndAllowWhileIdle failed: " + fallback.getMessage());
					alarmManager.set(AlarmManager.RTC_WAKEUP, nextAlarmInMilliseconds, pendingIntent);
				}
			}
		} else if (Build.VERSION.SDK_INT >= 19) {
			Log.d(TAG, "Alarm scheule using setExact, delay: " + delayInMilliseconds);
			// API 19-30: разрешение SCHEDULE_EXACT_ALARM здесь не требуется - оно появилось
			// только в Android 12 (targetSdk >= 31), а эта ветка исполняется лишь до API 30.
			// Lint проверяет вызов по targetSdk и версионную ветку не учитывает, поэтому
			// подавляем проверку точечно, на отдельном методе ниже (см. FORK-NOTES.md).
			setExactLegacyAlarm(alarmManager, nextAlarmInMilliseconds);
		} else {
			alarmManager.set(AlarmManager.RTC_WAKEUP, nextAlarmInMilliseconds,
					pendingIntent);
		}
	}

	/**
	 * Планирует точный будильник для API 19-30, где разрешение
	 * SCHEDULE_EXACT_ALARM не требуется (оно появилось только в Android 12 / targetSdk 31).
	 * Вынесено отдельным методом, чтобы {@link SuppressLint} действовал ровно на этот вызов
	 * и не заглушал проверку для остальных вызовов {@link AlarmManager} в классе.
	 */
	@SuppressLint("ScheduleExactAlarm")
	private void setExactLegacyAlarm(AlarmManager alarmManager, long triggerAtMillis) {
		alarmManager.setExact(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent);
	}

	/*
	 * This class sends PingReq packet to MQTT broker
	 */
	class AlarmReceiver extends BroadcastReceiver {
		private WakeLock wakelock;
		private final String wakeLockTag = MqttServiceConstants.PING_WAKELOCK
				+ that.comms.getClient().getClientId();

		@Override
        @SuppressLint("Wakelock")
		public void onReceive(final Context context, Intent intent) {
			// According to the docs, "Alarm Manager holds a CPU wake lock as
			// long as the alarm receiver's onReceive() method is executing.
			// This guarantees that the phone will not sleep until you have
			// finished handling the broadcast.", but this class still get
			// a wake lock to wait for ping finished.

			Log.d(TAG, "Sending Ping at:" + System.currentTimeMillis());

			PowerManager pm = (PowerManager) service
					.getSystemService(Service.POWER_SERVICE);
			wakelock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, wakeLockTag);
			wakelock.acquire();
			SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
			String formattedDate = sdf.format(new Date(System.currentTimeMillis()));
			RemoteLogger.log(context, Const.LOG_VERBOSE, "Sending MQTT Ping at:" + formattedDate);
			//RemoteLogger.log(context, Const.LOG_VERBOSE, "Sending MQTT Ping at:" + System.currentTimeMillis());
			PingDeathDetector.getInstance().registerPing();

			// Assign new callback to token to execute code after PingResq
			// arrives. Get another wakelock even receiver already has one,
			// release it until ping response returns.
			IMqttToken token = comms.checkForActivity(new IMqttActionListener() {

				@Override
				public void onSuccess(IMqttToken asyncActionToken) {
					RemoteLogger.log(context, Const.LOG_VERBOSE, "Ping success");
					Log.d(TAG, "Success. Release lock(" + wakeLockTag + "):"
							+ System.currentTimeMillis());
					//Release wakelock when it is done.
					wakelock.release();
				}

				@Override
				public void onFailure(IMqttToken asyncActionToken,
									  Throwable exception) {
					RemoteLogger.log(context, Const.LOG_INFO, "MQTT ping failure");
					Log.d(TAG, "Failure. Release lock(" + wakeLockTag + "):"
							+ System.currentTimeMillis());
					//Release wakelock when it is done.
					wakelock.release();
				}
			});


			if (token == null && wakelock.isHeld()) {
				RemoteLogger.log(context, Const.LOG_VERBOSE, "WakeLock released");
				wakelock.release();
			}
		}
	}
}
