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

package kz.qurity.mdm.launcher.json;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Снимок установленных приложений устройства (V41):
 * {@code PUT /rest/plugins/deviceapps/list/{number}}.
 *
 * <p>Ответ на команду {@code SCAN_APPS}. Артефакт здесь <b>не создаётся</b> — это
 * структурированный список, а не файл. Администратор затем выбирает приложения в панели
 * и импортирует их в конфигурацию.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class AppInventoryRequest {

    /** Жёсткий предел числа записей (значение должно совпадать с сервером). */
    public static final int MAX_ENTRIES = 2000;

    private java.util.List<AppEntry> entries;
    private Boolean truncated;

    public java.util.List<AppEntry> getEntries() {
        return entries;
    }

    public void setEntries(java.util.List<AppEntry> entries) {
        this.entries = entries;
    }

    public Boolean getTruncated() {
        return truncated;
    }

    public void setTruncated(Boolean truncated) {
        this.truncated = truncated;
    }

    /** Одна запись инвентаря: пакет, имя, версия, признак «системное». */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AppEntry {
        private String pkg;
        private String name;
        private String version;
        private Boolean system;
        private Boolean enabled;

        public String getPkg() {
            return pkg;
        }

        public void setPkg(String pkg) {
            this.pkg = pkg;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getVersion() {
            return version;
        }

        public void setVersion(String version) {
            this.version = version;
        }

        public Boolean getSystem() {
            return system;
        }

        public void setSystem(Boolean system) {
            this.system = system;
        }

        public Boolean getEnabled() {
            return enabled;
        }

        public void setEnabled(Boolean enabled) {
            this.enabled = enabled;
        }
    }
}
