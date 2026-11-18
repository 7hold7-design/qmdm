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

package kz.qurity.mdm.launcher.util;

import java.util.Arrays;
import java.util.List;

/**
 * Политика доступа к файловой системе для удалённой поддержки (B3).
 *
 * <p><b>Зачем отдельный класс на клиенте.</b> Сервер уже проверяет путь
 * ({@code RemoteSupportService.ALLOWED_PATH_PREFIXES}), но сервер и устройство — разные
 * стороны: путь проходит через push-payload и на устройстве попадает в файловые операции.
 * Клиент обязан проверить его <b>сам</b>, не полагаясь на то, что запрос пришёл от своего
 * сервера: защита в глубину ({@code 04-security-mdm.md} §2).
 *
 * <p><b>Правило: по умолчанию запрещено.</b> Разрешены только каталоги из
 * {@link #ALLOWED_PATH_PREFIXES}. Перечислять запрещённые бессмысленно — их всегда больше.
 *
 * <p><b>Почему отклоняем {@code ..}.</b> Формальный разбор пути
 * ({@code File.getCanonicalPath()}) на устройстве может резолвить симлинки непредсказуемо,
 * а {@code /sdcard/../data/system/...} обошёл бы префиксную проверку. Поэтому сегмент
 * {@code ..} запрещён целиком — простым и предсказуемым правилом.
 */
public final class FileAccessPolicy {

    /**
     * Каталоги, из которых разрешена выгрузка и перечисление файлов.
     * Список должен совпадать с серверным ({@code RemoteSupportService}).
     */
    public static final List<String> ALLOWED_PATH_PREFIXES = Arrays.asList(
            "/sdcard/",
            "/storage/emulated/0/",
            "/storage/self/primary/",
            "/mnt/sdcard/",
            "/data/local/tmp/"
    );

    /** Верхняя граница длины пути: длиннее — это уже не поддержка. */
    private static final int MAX_PATH_LENGTH = 1024;

    /** Предел числа записей в снимке каталога. */
    public static final int MAX_LISTING_ENTRIES = 2000;

    private FileAccessPolicy() {
        // утилитный класс
    }

    /** Абсолютный ли путь, без {@code ..} и внутри разрешённых каталогов. */
    public static boolean isAllowed(String rawPath) {
        if (rawPath == null || rawPath.isEmpty()) {
            return false;
        }
        // Управляющие символы (в т.ч. перевод строки и NUL) — отказ, а не «тихая правка»:
        // после удаления такого символа получился бы ДРУГОЙ путь, и запрошен был бы не тот
        // файл, который называл вызывающий. Честный отказ понятнее и безопаснее.
        if (containsControlCharacter(rawPath)) {
            return false;
        }
        String path = normalize(rawPath);
        if (path == null) {
            return false;
        }
        if (path.length() > MAX_PATH_LENGTH) {
            return false;
        }
        if (!path.startsWith("/")) {
            return false;
        }
        if (containsParentTraversal(path)) {
            return false;
        }
        return startsWithAllowedPrefix(path);
    }

    /** Есть ли в строке управляющий символ (включая {@code \n}, {@code \r}, NUL). */
    public static boolean containsControlCharacter(String value) {
        if (value == null) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            if (Character.isISOControl(value.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    /** Есть ли в пути сегмент {@code ..} (учитывая «/../», завершающий «/..» и «\»). */
    public static boolean containsParentTraversal(String path) {
        if (path == null) {
            return true;
        }
        String normalized = path.replace('\\', '/');
        for (String segment : normalized.split("/")) {
            if ("..".equals(segment)) {
                return true;
            }
        }
        return false;
    }

    /** Убирает управляющие символы и хвостовые разделители; пустое значение → {@code null}. */
    public static String normalize(String rawPath) {
        if (rawPath == null) {
            return null;
        }
        StringBuilder cleaned = new StringBuilder(rawPath.length());
        for (int i = 0; i < rawPath.length(); i++) {
            char c = rawPath.charAt(i);
            // Управляющие символы (в т.ч. перевод строки и NUL) в путь попадать не должны:
            // значение приходит из сети и уходит в файловые операции.
            if (!Character.isISOControl(c)) {
                cleaned.append(c == '\\' ? '/' : c);
            }
        }
        String path = cleaned.toString().trim();
        while (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        return path.isEmpty() ? null : path;
    }

    /** Имя файла из пути (для отображения в панели). */
    public static String fileNameOf(String path) {
        String normalized = normalize(path);
        if (normalized == null) {
            return null;
        }
        int slash = normalized.lastIndexOf('/');
        String name = slash >= 0 ? normalized.substring(slash + 1) : normalized;
        return name.isEmpty() ? null : name;
    }

    private static boolean startsWithAllowedPrefix(String path) {
        for (String prefix : ALLOWED_PATH_PREFIXES) {
            if (path.startsWith(prefix) || (path + "/").startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }
}
