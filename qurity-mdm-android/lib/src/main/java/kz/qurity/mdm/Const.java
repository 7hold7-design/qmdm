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

package kz.qurity.mdm;

class Const {
    static final String SERVICE_ACTION = "kz.qurity.mdm.action.Connect";
    static final String PACKAGE = "kz.qurity.mdm.launcher";
    static final String LEGACY_PACKAGE = "kz.qurity.mdm.legacy";

    public static final String INTENT_PUSH_NOTIFICATION_PREFIX = "kz.qurity.mdm.push.";
    public static final String INTENT_PUSH_NOTIFICATION_EXTRA = "kz.qurity.mdm.PUSH_DATA";

    public static final String LOG_TAG ="QurityMDMAPI";

    public static final String NOTIFICATION_CONFIG_UPDATED = "kz.qurity.mdm.push.configUpdated";

    public static final int QMDM_RECONNECT_DELAY_FIRST = 5000;
    public static final int QMDM_RECONNECT_DELAY_NEXT = 60000;
}
