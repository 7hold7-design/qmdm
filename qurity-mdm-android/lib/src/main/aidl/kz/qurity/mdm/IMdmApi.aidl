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

// IMdmApi.aidl
package kz.qurity.mdm;

// Declare any non-default types here with import statements

interface IMdmApi {
    /**
     * Get the MDM configuration (non-privileged, no sensitive info).
     *
     * NOTE: available to the launcher process only (technical debt #33).
     * External apps must use queryPrivilegedConfig(apiKey). Returns null
     * when the caller is not allowed.
     */
    Bundle queryConfig();

    /**
     * Send a log message
     */
    void log(long timestamp, int level, String packageId, String message);

    /**
     * Get app preference
     */
    String queryAppPreference(String packageId, String attr);

    /**
     * Set app preference
     */
    boolean setAppPreference(String packageId, String attr, String value);

    /**
     * Send app preferences to server
     */
    void commitAppPreferences(String packageId);

    // Added in library version 1.1.3
    // All new methods should be added at the end of the AIDL file!!!

    /**
     * Get the API version supported by the launcher (1.1.3 = 113)
     */
    int getVersion();

    /**
     * Get the MDM configuration (privileged, including IMEI and serial number)
     */
    Bundle queryPrivilegedConfig(String apiKey);

    /**
     * Set a custom field to send it to the server
     */
    void setCustom(int number, String value);
}
