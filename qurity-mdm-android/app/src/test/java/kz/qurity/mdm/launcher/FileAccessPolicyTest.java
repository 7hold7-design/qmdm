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

package kz.qurity.mdm.launcher;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import kz.qurity.mdm.launcher.util.FileAccessPolicy;

/**
 * Тесты политики доступа к файлам (B3).
 *
 * <p><b>Почему это важнее «счастливого пути».</b> Путь к файлу приходит на устройство
 * через push, то есть из сети. Если клиентская проверка ошибётся, один подделанный push
 * прочитает любые данные устройства и отправит их на сервер. Эти тесты фиксируют
 * инварианты: «по умолчанию запрещено», запрет {@code ..}, запрет относительных путей и
 * устойчивость к управляющим символам.
 */
public class FileAccessPolicyTest {

    @Test
    public void allowsPublicDirectories() {
        assertTrue(FileAccessPolicy.isAllowed("/sdcard/Download/report.pdf"));
        assertTrue(FileAccessPolicy.isAllowed("/storage/emulated/0/Documents/a.docx"));
        assertTrue(FileAccessPolicy.isAllowed("/storage/self/primary/DCIM/a.jpg"));
        assertTrue(FileAccessPolicy.isAllowed("/mnt/sdcard/a.log"));
        assertTrue(FileAccessPolicy.isAllowed("/data/local/tmp/a.log"));
    }

    @Test
    public void rejectsDirectoriesOutsideWhitelist() {
        // Системные и приватные каталоги приложений: чтение запрещено.
        assertFalse(FileAccessPolicy.isAllowed("/data/data/com.bank/files/db"));
        assertFalse(FileAccessPolicy.isAllowed("/system/bin/sh"));
        assertFalse(FileAccessPolicy.isAllowed("/data/system/users.xml"));
        assertFalse(FileAccessPolicy.isAllowed("/proc/self/maps"));
    }

    @Test
    public void rejectsParentTraversal() {
        // Обход белого списка через «..» — главная угроза при префиксной проверке.
        assertFalse(FileAccessPolicy.isAllowed("/sdcard/../data/system/users.xml"));
        assertFalse(FileAccessPolicy.isAllowed("/sdcard/Download/../../data/data/x"));
        assertFalse(FileAccessPolicy.isAllowed("/sdcard/Download/.."));
        // Обратные слэши нормализуются, значит обход через них тоже закрыт.
        assertFalse(FileAccessPolicy.isAllowed("/sdcard\\..\\data\\system"));
    }

    @Test
    public void rejectsRelativeAndEmptyPaths() {
        assertFalse(FileAccessPolicy.isAllowed("sdcard/Download"));
        assertFalse(FileAccessPolicy.isAllowed(""));
        assertFalse(FileAccessPolicy.isAllowed("   "));
        assertFalse(FileAccessPolicy.isAllowed(null));
    }

    @Test
    public void rejectsControlCharactersInPath() {
        // Перевод строки и NUL в пути — попытка «подкрасться» к внутреннему пути.
        assertFalse(FileAccessPolicy.isAllowed("/sdcard/Download/\nfile.txt"));
        assertFalse(FileAccessPolicy.isAllowed("/sdcard/Download\u0000file.txt"));
    }

    @Test
    public void normalizesPathTrailingSlashesAndBackslashes() {
        assertEquals("/sdcard/Download", FileAccessPolicy.normalize("/sdcard/Download///"));
        assertEquals("/sdcard/Download/a.txt", FileAccessPolicy.normalize("/sdcard/Download/a.txt"));
        assertEquals("/sdcard/Download", FileAccessPolicy.normalize("/sdcard\\Download"));
        assertNull(FileAccessPolicy.normalize("   "));
        assertNull(FileAccessPolicy.normalize(null));
    }

    @Test
    public void extractsFileName() {
        assertEquals("report.pdf", FileAccessPolicy.fileNameOf("/sdcard/Download/report.pdf"));
        assertEquals("report.pdf", FileAccessPolicy.fileNameOf("/sdcard/Download/report.pdf/"));
        // Хвостовой слэш нормализуется, поэтому у каталога возвращается его имя,
        // а не пустая строка — иначе в панели артефакт выглядел бы безымянным.
        assertEquals("Download", FileAccessPolicy.fileNameOf("/sdcard/Download/"));
        assertNull(FileAccessPolicy.fileNameOf(null));
        assertNull(FileAccessPolicy.fileNameOf("   "));
    }

    @Test
    public void directoryItselfIsAllowed() {
        // Проверяется и сам каталог (без завершающего слэша) — иначе нельзя было бы
        // запросить перечисление каталога.
        assertTrue(FileAccessPolicy.isAllowed("/sdcard/Download"));
        assertTrue(FileAccessPolicy.isAllowed("/sdcard"));
    }
}
