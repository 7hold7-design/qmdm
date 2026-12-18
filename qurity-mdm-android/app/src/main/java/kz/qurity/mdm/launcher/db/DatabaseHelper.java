/*
 * Qurity MDM: Open Source Android MDM Software
 * https://qurity.kz
 *
 * Copyright (C) 2019 Headwind Solutions LLC (http://h-sms.com)
 * Modified by Qurity MDM: rebranded and modified for Qurity MDM (see NOTICE).
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package kz.qurity.mdm.launcher.db;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import kz.qurity.mdm.launcher.util.StorageHelper;

public class DatabaseHelper extends SQLiteOpenHelper {
    // Next version should be 10 and versions must be increased by 10
    // to enable custom database changes
    // v6 — индексы по ts для таблиц-очередей (logs/locations/info_history)
    // v7 — декларативная идемпотентная схема (единый applySchema для onCreate/onUpgrade),
    //      устраняет дрейф onCreate↔onUpgrade и «duplicate column» при ALTER TABLE
    // v8 — точность/скорость/курс фикса: locations.accuracy/speed/bearing (метаданные
    //      измерения нужны серверу для «разброса» и привязки к дорогам)
    // v9 — очередь сообщений администратора (messages): сообщение переживает перезапуск
    //      приложения и дедуплицируется по messageId (приходит и по MQTT, и опросом)
    private static final int DATABASE_VERSION = 9;
    public static final String DATABASE_NAME = "qurity.mdm.launcher.sqlite";

    private static DatabaseHelper sInstance;

    private DatabaseHelper( Context context ) {
        // База (очередь логов/локаций/истории) должна быть доступна сразу после загрузки,
        // ещё до разблокировки устройства — поэтому храним её в device-protected storage (API 24+).
        super( StorageHelper.storageContext(context), DATABASE_NAME, null, DATABASE_VERSION);
    }

    public static synchronized DatabaseHelper instance(Context context) {
        if (sInstance == null) {
            sInstance = new DatabaseHelper(context.getApplicationContext());
        }
        return sInstance;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.beginTransaction();
        try {
            applySchema(db);
            db.setTransactionSuccessful();
        }
        catch ( Exception e ) {
            e.printStackTrace();
        }
        finally {
            db.endTransaction();
        }
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        db.beginTransaction();
        try {
            // Декларативная схема: все операторы идемпотентны (IF NOT EXISTS / PRAGMA-проверка
            // колонок), поэтому один и тот же код безопасно применяется и к свежей БД, и к
            // любой существующей. Единый источник истины — applySchema().
            applySchema(db);
            db.setTransactionSuccessful();
        } catch ( Exception e ) {
            e.printStackTrace();
        }
        finally {
            db.endTransaction();
        }
    }

    /**
     * Идемпотентно приводит схему БД к актуальному виду.
     *
     * <p>Вызывается и из {@link #onCreate}, и из {@link #onUpgrade}. Все операции
     * безопасны при повторном прогоне:
     * <ul>
     *   <li>таблицы и индексы — {@code CREATE ... IF NOT EXISTS};</li>
     *   <li>колонки, добавленные в поздних версиях, — через {@link #ensureColumn}
     *       (проверка по {@code PRAGMA table_info}), т.к. у {@code ALTER TABLE ADD COLUMN}
     *       нет формы {@code IF NOT EXISTS}.</li>
     * </ul>
     * Благодаря этому отсутствует «дрейф» между {@code onCreate} и {@code onUpgrade}, а
     * БД, у которой предыдущая миграция не применилась (например, из-за ошибки в старом
     * коде), будет дособрана при следующем открытии.
     */
    private void applySchema(SQLiteDatabase db) {
        db.execSQL(LogTable.getCreateTableSql());
        db.execSQL(LogConfigTable.getCreateTableSql());
        db.execSQL(InfoHistoryTable.getCreateTableSql());
        db.execSQL(RemoteFileTable.getCreateTableSql());
        db.execSQL(LocationTable.getCreateTableSql());
        // v9: очередь сообщений администратора (переживает перезапуск, дедуп по messageId).
        db.execSQL(MessageTable.getCreateTableSql());

        db.execSQL(LogTable.getCreateIndexesSql());
        db.execSQL(LocationTable.getCreateIndexesSql());
        db.execSQL(InfoHistoryTable.getCreateIndexesSql());
        db.execSQL(MessageTable.getCreateIndexesSql());

        // Колонки, появившиеся в v4 (ALTER TABLE ADD COLUMN) — добавляем только если их нет.
        ensureColumn(db, "info_history", "deviceMemoryTotal", "INTEGER");
        ensureColumn(db, "info_history", "deviceMemoryAvailable", "INTEGER");

        // v8: метаданные фикса в очереди геолокации. Добавляются к существующим БД
        // (устройство, обновившее APK, сохраняет свою неотправленную очередь).
        ensureColumn(db, "locations", "accuracy", "REAL");
        ensureColumn(db, "locations", "speed", "REAL");
        ensureColumn(db, "locations", "bearing", "REAL");
    }

    /**
     * Добавляет колонку, если её ещё нет (идемпотентная замена {@code ALTER TABLE ADD COLUMN}).
     * Имя таблицы/колонки — из доверенного кода (не из данных клиента), инъекция невозможна.
     */
    private void ensureColumn(SQLiteDatabase db, String table, String column, String type) {
        Cursor cursor = null;
        boolean exists = false;
        try {
            cursor = db.rawQuery("PRAGMA table_info(" + table + ")", null);
            int nameIndex = cursor.getColumnIndex("name");
            while (cursor.moveToNext()) {
                if (column.equals(cursor.getString(nameIndex))) {
                    exists = true;
                    break;
                }
            }
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        if (!exists) {
            db.execSQL("ALTER TABLE " + table + " ADD " + column + " " + type);
        }
    }
}
