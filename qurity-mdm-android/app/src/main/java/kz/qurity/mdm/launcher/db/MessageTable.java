package kz.qurity.mdm.launcher.db;

import android.annotation.SuppressLint;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.util.ArrayList;
import java.util.List;

import kz.qurity.mdm.launcher.json.LocalMessage;

/**
 * Локальная очередь сообщений администратора (Этап 1).
 *
 * <p><b>Зачем таблица, а не память.</b> Сообщение приходит push-ом (MQTT) или опросом раз в
 * 15 минут; приложение в этот момент может быть перезапущено — сообщение должно дождаться показа
 * ({@code .clinerules/01-android-client.md} §1.2). Плюс нужен дедуп: одна и та же рассылка
 * приходит и по MQTT, и опросом — {@code messages.messageId} объявлен PRIMARY KEY, вставка
 * повторного сообщения игнорируется ({@code INSERT OR IGNORE}).
 *
 * <p><b>Что хранится.</b> Только текст сообщения и служебные отметки времени. Секретов нет;
 * текст в логи не выводится ({@code 04-security-mdm.md} §1.2). Очередь чистится сама:
 * просроченные и старые (30 дней) записи удаляются при очередной записи.
 */
public class MessageTable {

    private static final String CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS messages (" +
                    "messageId TEXT PRIMARY KEY NOT NULL, " +
                    "commandId TEXT, " +
                    "sender TEXT, " +
                    "title TEXT, " +
                    "text TEXT, " +
                    "severity TEXT, " +
                    "requireAck INTEGER NOT NULL DEFAULT 0, " +
                    "expiresAt INTEGER, " +
                    "createdAt INTEGER, " +
                    "shownAt INTEGER, " +
                    "readAt INTEGER" +
                    ")";

    private static final String CREATE_INDEX =
            "CREATE INDEX IF NOT EXISTS idx_messages_created ON messages(createdAt)";

    /** Сколько дней хранить сообщения, по которым ничего не делали. */
    private static final long RETENTION_MS = 30L * 24 * 60 * 60 * 1000;

    private MessageTable() {
    }

    public static String getCreateTableSql() {
        return CREATE_TABLE;
    }

    public static String getCreateIndexesSql() {
        return CREATE_INDEX;
    }

    /**
     * Кладёт сообщение в очередь. Повторная вставка того же {@code messageId} игнорируется —
     * сообщение не показывается дважды, если пришло и по MQTT, и опросом.
     *
     * @return {@code true}, если запись новая (её ещё нужно показать)
     */
    public static boolean save(SQLiteDatabase db, LocalMessage message) {
        if (message == null || message.getMessageId() == null) {
            return false;
        }
        try {
            ContentValues values = new ContentValues();
            values.put("messageId", message.getMessageId());
            values.put("commandId", message.getCommandId());
            values.put("sender", message.getSender());
            values.put("title", message.getTitle());
            values.put("text", message.getText());
            values.put("severity", message.getSeverity());
            values.put("requireAck", message.isRequireAck() ? 1 : 0);
            values.put("expiresAt", message.getExpiresAt());
            values.put("createdAt", message.getCreatedAt());
            long rowId = db.insertWithOnConflict("messages", null, values,
                    SQLiteDatabase.CONFLICT_IGNORE);
            if (rowId >= 0) {
                purgeStale(db);
            }
            return rowId >= 0;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    /** Сообщение по идентификатору рассылки (или {@code null}). */
    public static LocalMessage find(SQLiteDatabase db, String messageId) {
        if (messageId == null) {
            return null;
        }
        Cursor cursor = null;
        try {
            cursor = db.rawQuery("SELECT * FROM messages WHERE messageId = ?",
                    new String[]{messageId});
            if (cursor.moveToFirst()) {
                return read(cursor);
            }
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return null;
    }

    /**
     * Сообщения, которые нужно показать сейчас: не просроченные и (ещё не показанные либо
     * требующие подтверждения, которое пользователь не дал).
     *
     * <p>Порядок — от старых к новым: пользователь видит сообщения в том порядке, в каком они
     * приходили.
     */
    public static List<LocalMessage> selectToShow(SQLiteDatabase db, long now, int limit) {
        List<LocalMessage> result = new ArrayList<>();
        Cursor cursor = null;
        try {
            cursor = db.rawQuery(
                    "SELECT * FROM messages "
                            + "WHERE (expiresAt IS NULL OR expiresAt = 0 OR expiresAt > ?) "
                            + "AND (shownAt IS NULL OR shownAt = 0 "
                            + "     OR (requireAck = 1 AND (readAt IS NULL OR readAt = 0))) "
                            + "ORDER BY createdAt ASC LIMIT ?",
                    new String[]{Long.toString(now), Integer.toString(limit)});
            while (cursor.moveToNext()) {
                result.add(read(cursor));
            }
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return result;
    }

    /** Отметка «показано» (идемпотентно: повторная отметка не перезаписывает время). */
    public static void markShown(SQLiteDatabase db, String messageId, long timestamp) {
        if (messageId == null) {
            return;
        }
        try {
            db.execSQL("UPDATE messages SET shownAt = ? WHERE messageId = ? "
                    + "AND (shownAt IS NULL OR shownAt = 0)", new Object[]{timestamp, messageId});
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /** Отметка «прочитано» («Ознакомлен»). */
    public static void markRead(SQLiteDatabase db, String messageId, long timestamp) {
        if (messageId == null) {
            return;
        }
        try {
            db.execSQL("UPDATE messages SET readAt = ? WHERE messageId = ? "
                    + "AND (readAt IS NULL OR readAt = 0)", new Object[]{timestamp, messageId});
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /** Убирает просроченные и очень старые записи (очередь не должна расти вечно). */
    public static void purgeStale(SQLiteDatabase db) {
        long now = System.currentTimeMillis();
        try {
            db.execSQL("DELETE FROM messages WHERE (expiresAt IS NOT NULL AND expiresAt > 0 "
                            + "AND expiresAt < ?) OR (createdAt IS NOT NULL AND createdAt < ?)",
                    new Object[]{now, now - RETENTION_MS});
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * Чтение строки курсора (позиции колонок ищутся по имени — схема может расти).
     *
     * <p>{@code @SuppressLint("Range")} — как в {@code LogTable}: имена колонок заданы здесь же,
     * в {@code CREATE TABLE}, то есть собраны из кода, а не из данных. {@code -1} означал бы
     * расхождение кода и схемы (её и ловит миграция через {@code applySchema}).
     */
    @SuppressLint("Range")
    private static LocalMessage read(Cursor cursor) {
        LocalMessage message = new LocalMessage();
        message.setMessageId(cursor.getString(cursor.getColumnIndex("messageId")));
        message.setCommandId(cursor.getString(cursor.getColumnIndex("commandId")));
        message.setSender(cursor.getString(cursor.getColumnIndex("sender")));
        message.setTitle(cursor.getString(cursor.getColumnIndex("title")));
        message.setText(cursor.getString(cursor.getColumnIndex("text")));
        message.setSeverity(cursor.getString(cursor.getColumnIndex("severity")));
        message.setRequireAck(cursor.getInt(cursor.getColumnIndex("requireAck")) == 1);
        message.setExpiresAt(cursor.getLong(cursor.getColumnIndex("expiresAt")));
        message.setCreatedAt(cursor.getLong(cursor.getColumnIndex("createdAt")));
        message.setShownAt(cursor.getLong(cursor.getColumnIndex("shownAt")));
        message.setReadAt(cursor.getLong(cursor.getColumnIndex("readAt")));
        return message;
    }
}
