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

package kz.qurity.mdm.launcher.helper;

import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.util.Log;


import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.R;
import kz.qurity.mdm.launcher.util.LegacyUtils;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.Utils;

import java.io.IOException;
import java.io.InputStreamReader;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.util.Enumeration;
import java.util.LinkedList;
import java.util.List;

public class CertInstaller {
    public static List<String> getCertificates(Context context) {
        String[] names = context.getResources().getStringArray(R.array.certificates);
        if (names == null) {
            return null;
        }
        List<String> result = new LinkedList<>();
        for (String name : names) {
            try {
                String cert = Utils.loadStreamAsString(new InputStreamReader(context.getAssets().open(name)));
                if (cert != null) {
                    result.add(cert);
                } else {
                    Log.e(Const.LOG_TAG, "Failed to read certificate " + name);
                }
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
        return result;
    }

    public static boolean installCertificate(Context context, String cert) {
        try {
            DevicePolicyManager dpm = (DevicePolicyManager) context.getSystemService(Context.DEVICE_POLICY_SERVICE);
            if (dpm == null) {
                return false;
            }
            ComponentName adminComponentName = LegacyUtils.getAdminComponentName(context);
            byte[] bytes = cert.getBytes();
            // Идемпотентность (дефект 2026-12-07). installCertificatesFromAssets() вызывается
            // при КАЖДОМ старте приложения (MainActivity/InitialSetupActivity), а installCaCert()
            // порождает системное уведомление «Сертификаты ЦС установлены». Уже доверенный
            // сертификат не переустанавливаем — иначе уведомление всплывает на каждом запуске,
            // хотя сертификат уже стоит. Безопасная деградация: не смогли проверить — ставим.
            // hasCaCertInstalled — API 21; minSdk проекта 24, доп. проверка версии не нужна.
            try {
                if (dpm.hasCaCertInstalled(adminComponentName, bytes)) {
                    RemoteLogger.log(context, Const.LOG_DEBUG,
                            "CA certificate (assets) already installed, skipping");
                    return true;
                }
            } catch (Exception e) {
                RemoteLogger.log(context, Const.LOG_DEBUG,
                        "CA (assets) presence check failed: " + e.getMessage());
            }
            boolean res = dpm.installCaCert(adminComponentName, bytes);
            return res;
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        }
    }

    public static void installCertificatesFromAssets(Context context) {
        List<String> certs = getCertificates(context);
        if (certs == null || certs.size() == 0) {
            return;
        }
        for (String cert : certs) {
            installCertificate(context, cert);
        }
    }

    public static List<String> getInstalledCerts() {
        try {
            List<String> result = new LinkedList<>();
            KeyStore ks = KeyStore.getInstance("AndroidCAStore");

            if (ks != null) {
                ks.load(null, null);
                Enumeration<String> aliases = ks.aliases();

                while (aliases.hasMoreElements()) {
                    String alias = aliases.nextElement();
                    java.security.cert.X509Certificate cert = (java.security.cert.X509Certificate) ks.getCertificate(alias);
                    result.add(cert.getIssuerDN().getName());
                }

                return result;
            }
        } catch (IOException e) {
            e.printStackTrace();
        } catch (KeyStoreException e) {
            e.printStackTrace();
        } catch (java.security.cert.CertificateException e) {
            e.printStackTrace();
        } catch (NoSuchAlgorithmException e) {
            e.printStackTrace();
        }
        return null;
    }
}
