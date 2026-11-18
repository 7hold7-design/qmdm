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

import android.annotation.SuppressLint;
import android.database.Cursor;
import android.database.SQLException;
import android.database.sqlite.SQLiteDatabase;

import java.util.LinkedList;
import java.util.List;

public class LocationTable {
    private static final String CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS locations (" +
                    "_id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "ts INTEGER, " +
                    "lat REAL, " +
                    "lon REAL " +
                    ")";
    private static final String SELECT_LAST_LOCATION =
            "SELECT * FROM locations ORDER BY ts LIMIT ?";
    private static final String INSERT_LOCATIONS =
            "INSERT OR IGNORE INTO locations(ts, lat, lon) " +
            "VALUES (?, ?, ?)";
    private static final String DELETE_FROM_LOCATION =
            "DELETE FROM locations WHERE _id=?";
    private static final String DELETE_OLD_ITEMS =
            "DELETE FROM locations WHERE ts < ?";

    public static class Location {
        private long _id;
        private long ts;
        private double lat;
        private double lon;

        public Location() {}

        public Location(android.location.Location location) {
            this.ts = location.getTime();
            this.lat = location.getLatitude();
            this.lon = location.getLongitude();
        }

        @SuppressLint("Range")
        public Location(Cursor cursor) {
            _id = cursor.getLong(cursor.getColumnIndex("_id"));
            ts = cursor.getLong(cursor.getColumnIndex("ts"));
            lat = cursor.getDouble(cursor.getColumnIndex("lat"));
            lon = cursor.getDouble(cursor.getColumnIndex("lon"));
        }

        public long getId() {
            return _id;
        }

        public void setId(int id) {
            this._id = id;
        }

        public long getTs() {
            return ts;
        }

        public void setTs(long ts) {
            this.ts = ts;
        }

        public double getLat() {
            return lat;
        }

        public void setLat(double lat) {
            this.lat = lat;
        }

        public double getLon() {
            return lon;
        }

        public void setLon(double lon) {
            this.lon = lon;
        }
    }

    public static String getCreateTableSql() {
        return CREATE_TABLE;
    }

    /**
     * Индексы таблицы очереди геолокации.
     *
     * <p>Обслуживает {@code SELECT * FROM locations ORDER BY ts LIMIT ?} и
     * {@code DELETE FROM locations WHERE ts < ?}.
     */
    public static String getCreateIndexesSql() {
        return "CREATE INDEX IF NOT EXISTS idx_locations_ts ON locations(ts)";
    }

    public static void insert(SQLiteDatabase db, Location location) {
        try {
            db.execSQL(INSERT_LOCATIONS, new Object[]{
                    location.getTs(),
                    location.getLat(),
                    location.getLon()
            });
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public static void deleteOldItems(SQLiteDatabase db) {
        long oldTs = System.currentTimeMillis() - 24 * 60 * 60 * 1000L;
        try {
            db.execSQL(DELETE_OLD_ITEMS, new Object[]{
                    oldTs
            });
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    public static void delete(SQLiteDatabase db, List<Location> items) {
        db.beginTransaction();
        try {
            for (Location item : items) {
                db.execSQL(DELETE_FROM_LOCATION, new Object[]{
                        item.getId()
                });
            }
            db.setTransactionSuccessful();
        } catch (SQLException e) {
            e.printStackTrace();
        } finally {
            db.endTransaction();
        }
    }

    public static List<Location> select(SQLiteDatabase db, int limit) {
        Cursor cursor = db.rawQuery( SELECT_LAST_LOCATION, new String[] {
                Integer.toString(limit)
        });
        List<Location> result = new LinkedList<>();

        boolean isDataNotEmpty = cursor.moveToFirst();
        while (isDataNotEmpty) {
            Location item = new Location(cursor);
            result.add(item);
            isDataNotEmpty = cursor.moveToNext();
        }
        cursor.close();

        return result;
    }
}
