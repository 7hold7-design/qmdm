/*
 * Qurity MDM: Open Source Android MDM Software
 * https://qurity.kz
 *
 * Copyright (C) 2026 Qurity MDM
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

package kz.qurity.mdm.launcher.worker;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.io.File;
import java.security.MessageDigest;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.ArtifactDeclareRequest;
import kz.qurity.mdm.launcher.json.ArtifactDeclareResponse;
import kz.qurity.mdm.launcher.json.ArtifactStatusRequest;
import kz.qurity.mdm.launcher.server.ServerServiceKeeper;
import kz.qurity.mdm.launcher.server.ServerService;
import kz.qurity.mdm.launcher.util.FileAccessPolicy;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.ResponseUtils;
import kz.qurity.mdm.launcher.util.StorageHelper;

import okhttp3.MediaType;
import okhttp3.RequestBody;
import okhttp3.ResponseBody;
import retrofit2.Response;

/**
 * Выгрузка артефакта удалённой поддержки (B3): заявка → передача → отчёт о статусе.
 *
 * <p><b>Зачем WorkManager, а не «просто поток».</b> Передача файла может не удаться по сети,
 * и её нужно <b>повторить</b> (в т.ч. после перезапуска приложения): WorkManager гарантирует
 * выполнение и хранит состояние в CE-хранилище. Прямой фон здесь не подходит — результат
 * нужен серверу, а не UI.
 *
 * <p><b>Почему три шага, а не один.</b> Сервер не может принять бинарное тело в общем
 * контуре: HMAC-подпись строится по телу как UTF-8-строке. Поэтому сначала устройство
 * <b>заявляет</b> артефакт (размер + SHA-256) и получает одноразовый токен, затем передаёт
 * содержимое по токену, а расхождение SHA-256 сервер отвергает.
 *
 * <p><b>Контроль пути.</b> Файл выгружается только из белого списка каталогов
 * ({@link FileAccessPolicy}): сервер путь проверяет, но клиент обязан проверить его сам —
 * путь приходит из сети ({@code 04-security-mdm.md} §2).
 *
 * <p><b>Статус — всегда.</b> И успех, и сбой сообщаются серверу: без отчёта команда
 * осталась бы «отправленной» навсегда, и администратор не понял бы, ждать ему или уже поздно.
 */
public class ArtifactUploadWorker extends Worker {

    private static final String WORK_TAG_ARTIFACT_UPLOAD =
            "kz.qurity.mdm.launcher.WORK_TAG_ARTIFACT_UPLOAD";

    private static final String KEY_ARTIFACT_ID = "artifactId";
    private static final String KEY_KIND = "kind";
    private static final String KEY_PATH = "path";
    private static final String KEY_COMMAND_ID = "commandId";

    /**
     * Ставит задачу выгрузки артефакта.
     *
     * @param artifactId идентификатор записи, созданной сервером при отправке команды
     * @param kind       {@code SCREENSHOT} либо {@code PULLED_FILE}
     * @param path       путь на устройстве (для файловых команд; для снимка — {@code null})
     * @param commandId  идентификатор команды (для трассировки; может быть {@code null})
     */
    public static void schedule(Context context, Long artifactId, String kind, String path,
                                String commandId) {
        Data data = new Data.Builder()
                .putLong(KEY_ARTIFACT_ID, artifactId != null ? artifactId : -1L)
                .putString(KEY_KIND, kind)
                .putString(KEY_PATH, path)
                .putString(KEY_COMMAND_ID, commandId)
                .build();
        // Без сетевого ограничения (исправление 2026-12-05): WorkManager для NetworkType.CONNECTED
        // требует сеть с признаком VALIDATED (проверка доступа в интернет). На корпоративной APN
        // сервер доступен, а интернет-валидация не проходит (PARTIAL_CONNECTIVITY) — задача не
        // запускалась ВООБЩЕ (dumpsys jobscheduler: Unsatisfied constraints: CONNECTIVITY).
        // Надёжность даёт сам воркер: при сбое он вернёт Result.retry() с задержкой.
        OneTimeWorkRequest request = new OneTimeWorkRequest.Builder(ArtifactUploadWorker.class)
                .addTag(Const.WORK_TAG_COMMON)
                .setInputData(data)
                .build();
        Log.i(Const.LOG_TAG, "ArtifactUploadWorker scheduled for artifact " + artifactId);
        // Уникальное имя на артефакт: повторная доставка push не создаст вторую задачу,
        // а заменит прежнюю — иначе файл загружался бы дважды.
        WorkManager.getInstance(context.getApplicationContext())
                .enqueueUniqueWork(WORK_TAG_ARTIFACT_UPLOAD + ":" + artifactId,
                        ExistingWorkPolicy.REPLACE, request);
    }

    private final Context context;
    private final SettingsHelper settingsHelper;

    public ArtifactUploadWorker(@NonNull Context context, @NonNull WorkerParameters params) {
        super(context, params);
        this.context = context.getApplicationContext();
        this.settingsHelper = SettingsHelper.getInstance(context);
    }

    @Override
    public Result doWork() {
        // Direct Boot: внешнее хранилище и CE-кэш недоступны до разблокировки.
        // Сервер повторит доставку команды после USER_UNLOCKED.
        if (!StorageHelper.isUserUnlocked(context)) {
            RemoteLogger.log(context, Const.LOG_INFO,
                    "ArtifactUploadWorker: user locked, deferring artifact upload");
            return Result.retry();
        }

        long artifactIdRaw = getInputData().getLong(KEY_ARTIFACT_ID, -1L);
        Long artifactId = artifactIdRaw > 0 ? artifactIdRaw : null;
        String kind = getInputData().getString(KEY_KIND);
        String path = getInputData().getString(KEY_PATH);

        if (kind == null) {
            RemoteLogger.log(context, Const.LOG_WARN, "Artifact upload failed: no kind specified");
            return Result.failure();
        }

        // Шаг 1: получить содержимое (снимок экрана или файл).
        Source source = obtainSource(kind, path);
        if (source.error != null) {
            if (source.retryable) {
                // Временный отказ (например, платформенный rate-limit takeScreenshot, код 3):
                // НЕ помечаем артефакт FAILED, а повторяем позже с задержкой WorkManager.
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Artifact source temporarily failed, will retry: " + source.error);
                return Result.retry();
            }
            RemoteLogger.log(context, Const.LOG_WARN, "Artifact source failed: " + source.error);
            reportStatus(artifactId, ArtifactStatusRequest.STATUS_FAILED, source.error);
            return Result.failure();
        }

        try {
            if (!upload(source, artifactId, kind)) {
                // Сеть/сервер подвели — повторим позже. Статус «сбой» здесь НЕ отправляем:
                // иначе временный сбой сети выглядел бы как отказ устройства.
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Artifact upload failed, will retry: " + kind);
                return Result.retry();
            }
            RemoteLogger.log(context, Const.LOG_INFO, "Artifact uploaded: " + kind);
            return Result.success();
        } finally {
            // Локальная копия больше не нужна: содержимое живёт на сервере. Снимок экрана
            // во внутреннем хранилище — приватные данные, оставлять его не следует.
            deleteQuietly(source.file);
        }
    }

    /** Источник содержимого: файл и, при отказе, причина (текст для панели). */
    private static final class Source {
        final File file;
        final String kind;
        final String originalName;
        final String mime;
        final String error;
        /** Отказ временный (rate-limit снимка) — надо повторить, а не помечать FAILED. */
        final boolean retryable;

        private Source(File file, String kind, String originalName, String mime,
                       String error, boolean retryable) {
            this.file = file;
            this.kind = kind;
            this.originalName = originalName;
            this.mime = mime;
            this.error = error;
            this.retryable = retryable;
        }

        static Source failed(String message) {
            return new Source(null, null, null, null, message, false);
        }

        static Source retryable(String message) {
            return new Source(null, null, null, null, message, true);
        }
    }

    /** Готовит содержимое: снимок экрана либо файл из разрешённого каталога. */
    private Source obtainSource(String kind, String path) {
        if (ArtifactDeclareRequest.KIND_SCREENSHOT.equals(kind)) {
            return obtainScreenshot();
        }
        if (ArtifactDeclareRequest.KIND_PULLED_FILE.equals(kind)) {
            return obtainFile(path);
        }
        return Source.failed("Unknown artifact kind: " + kind);
    }

    /**
     * Делает снимок экрана.
     *
     * <p>Проверка версии нужна даже несмотря на то, что сервер уже отказал бы на
     * {@code apiLevel < 30}: push мог прийти со старого сервера, а падать нельзя.
     */
    private Source obtainScreenshot() {
        if (!kz.qurity.mdm.launcher.pro.service.ScreenshotCapture.isSupported()) {
            return Source.failed("Screenshot requires Android 11 (API 30)");
        }
        File target = new File(context.getCacheDir(), "artifact-shot-" + System.currentTimeMillis() + ".png");
        kz.qurity.mdm.launcher.pro.service.ScreenshotCapture.Result result =
                kz.qurity.mdm.launcher.pro.service.ScreenshotCapture.capture(target);
        if (!result.isSuccess()) {
            deleteQuietly(target);
            // Временный отказ (rate-limit снимка, код 3) — повторим, а не помечаем FAILED.
            return result.isRetryable()
                    ? Source.retryable(result.getError())
                    : Source.failed(result.getError());
        }
        return new Source(result.getFile(), ArtifactDeclareRequest.KIND_SCREENSHOT,
                "screenshot.png", "image/png", null, false);
    }

    /**
     * Готовит файл к выгрузке.
     *
     * <p><b>Путь проверяется здесь, а не только на сервере.</b> Он приходит через push,
     * то есть из сети; клиент обязан применить собственный белый список — иначе один
     * подделанный push читал бы любые данные устройства.
     */
    private Source obtainFile(String path) {
        if (!FileAccessPolicy.isAllowed(path)) {
            return Source.failed("Path is not allowed for download");
        }
        File file = new File(path);
        if (!file.exists()) {
            return Source.failed("File not found on device");
        }
        if (file.isDirectory()) {
            return Source.failed("Path is a directory");
        }
        if (!file.canRead()) {
            return Source.failed("File is not readable");
        }
        String name = FileAccessPolicy.fileNameOf(path);
        return new Source(file, ArtifactDeclareRequest.KIND_PULLED_FILE,
                name, "application/octet-stream", null, false);
    }

    /** Удаляет файл, не бросая исключений (уборка — не место для сбоя задачи). */
    private static void deleteQuietly(File file) {
        if (file == null) {
            return;
        }
        try {
            if (file.exists() && !file.delete()) {
                Log.w(Const.LOG_TAG, "Failed to delete local artifact copy: " + file.getName());
            }
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Failed to delete local artifact copy: " + e.getMessage());
        }
    }

    /**
     * Заявка → передача содержимого → отчёт об успехе.
     *
     * <p>Основной и вторичный серверы пробуются так же, как в остальном сетевом коде
     * ({@code .clinerules/01-android-client.md} §2.4–2.5): при недоступности основного
     * выгрузка повторяется на резервном адресе.
     *
     * @return {@code false} — сбой, имеет смысл повторить позже
     */
    private boolean upload(Source source, Long artifactId, String kind) {
        ServerService primary = ServerServiceKeeper.getServerServiceInstance(context);
        ServerService secondary = ServerServiceKeeper.getSecondaryServerServiceInstance(context);
        String project = settingsHelper.getServerProject();
        String deviceId = settingsHelper.getDeviceId();

        for (int attempt = 0; attempt < 2; attempt++) {
            ServerService service = attempt == 0 ? primary : secondary;
            try {
                if (uploadVia(service, project, deviceId, source, artifactId, kind)) {
                    return true;
                }
            } catch (Exception e) {
                RemoteLogger.log(context, Const.LOG_WARN,
                        "Artifact upload failed (" + (attempt == 0 ? "primary" : "secondary")
                                + "): " + e.getMessage());
            }
        }
        return false;
    }


    /** Один проход выгрузки на конкретном сервере. */
    private boolean uploadVia(ServerService service, String project, String deviceId,
                              Source source, Long artifactId, String kind) throws Exception {
        // ---- Шаг 1: заявка. Размер и SHA-256 сообщаются ДО передачи тела: сервер откажет,
        // если файл больше лимита, и трафик не будет потрачен зря.
        String sha256 = sha256Of(source.file);
        if (sha256 == null) {
            return false;
        }

        ArtifactDeclareRequest declare = new ArtifactDeclareRequest();
        declare.setKind(kind);
        declare.setOriginalName(source.originalName);
        declare.setMime(source.mime);
        declare.setSizeBytes(source.file.length());
        declare.setSha256(sha256);
        declare.setArtifactId(artifactId);

        Response<ArtifactDeclareResponse> declareResponse =
                service.declareArtifact(project, deviceId, declare).execute();
        ArtifactDeclareResponse declared = ResponseUtils.body(declareResponse);
        if (declared == null || declared.getUploadToken() == null) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Artifact declare failed (HTTP " + ResponseUtils.code(declareResponse) + ")");
            return false;
        }

        // ---- Шаг 2: передача содержимого по одноразовому токену. Запрос БЕЗ подписи
        // (SignatureInterceptor пропускает этот путь): тело бинарное.
        RequestBody body = RequestBody.create(source.file, MediaType.parse(source.mime));
        Response<ResponseBody> uploadResponse =
                service.uploadArtifactContent(project, declared.getUploadToken(), body).execute();
        if (!ResponseUtils.isSuccessful(uploadResponse)) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Artifact content upload failed (HTTP " + ResponseUtils.code(uploadResponse) + ")");
            return false;
        }

        // ---- Шаг 3: отчёт об успехе. Без него команда в панели осталась бы «отправленной»
        // навсегда, хотя артефакт уже готов.
        reportStatus(declared.getArtifactId(), ArtifactStatusRequest.STATUS_READY, null);
        return true;
    }

    /**
     * Сообщает серверу судьбу артефакта ({@code READY}/{@code FAILED}).
     *
     * <p>Сбой отчёта не считается сбоем выгрузки: содержимое уже принято, а отчёт —
     * уточнение состояния для панели. Поэтому здесь только лог.
     */
    private void reportStatus(Long artifactId, String status, String errorMessage) {
        if (artifactId == null) {
            // Артефакт не запрашивался из панели — сообщать нечего.
            return;
        }
        ArtifactStatusRequest request = new ArtifactStatusRequest();
        request.setStatus(status);
        request.setArtifactId(artifactId);
        request.setErrorMessage(errorMessage);

        String project = settingsHelper.getServerProject();
        String deviceId = settingsHelper.getDeviceId();
        try {
            Response<ResponseBody> response = ServerServiceKeeper.getServerServiceInstance(context)
                    .reportArtifactStatus(project, deviceId, request).execute();
            if (ResponseUtils.isSuccessful(response)) {
                return;
            }
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Artifact status report failed (primary): " + e.getMessage());
        }
        try {
            ServerServiceKeeper.getSecondaryServerServiceInstance(context)
                    .reportArtifactStatus(project, deviceId, request).execute();
        } catch (Exception e) {
            RemoteLogger.log(context, Const.LOG_WARN,
                    "Artifact status report failed (secondary): " + e.getMessage());
        }
    }

    /** SHA-256 файла, посчитанный стримом ({@code null} — файл недоступен). */
    private static String sha256Of(File file) {
        try (java.io.InputStream in = new java.io.FileInputStream(file)) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
            return toHex(digest.digest());
        } catch (Exception e) {
            Log.w(Const.LOG_TAG, "Failed to compute artifact checksum: " + e.getMessage());
            return null;
        }
    }

    /**
     * Hex-строка из байтов (нижний регистр).
     *
     * <p>Собственная реализация, а не {@code java.util.HexFormat}: он появился только в
     * Java 17 / Android 13, а приложение поддерживает {@code minSdk 16}.
     */
    private static String toHex(byte[] bytes) {
        StringBuilder hex = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            hex.append(Character.forDigit((b >> 4) & 0xF, 16));
            hex.append(Character.forDigit(b & 0xF, 16));
        }
        return hex.toString();
    }
}

