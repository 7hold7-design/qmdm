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

package kz.qurity.mdm.launcher.ui;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.widget.Toast;

import androidx.databinding.DataBindingUtil;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.R;
import kz.qurity.mdm.launcher.databinding.ActivityInitialSetupBinding;
import kz.qurity.mdm.launcher.helper.CertInstaller;
import kz.qurity.mdm.launcher.helper.ConfigUpdater;
import kz.qurity.mdm.launcher.helper.DialogStyleHelper;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.json.Application;
import kz.qurity.mdm.launcher.json.RemoteFile;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.service.ServiceHelper;
import kz.qurity.mdm.launcher.util.BackgroundRunner;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.StorageHelper;
import kz.qurity.mdm.launcher.util.Utils;

public class InitialSetupActivity extends BaseActivity implements ConfigUpdater.UINotifier {
    private ActivityInitialSetupBinding binding;
    private ConfigUpdater configUpdater;
    private SettingsHelper settingsHelper;
    private boolean configuring = false;

    @Override
    protected void onCreate( Bundle savedInstanceState ) {
        super.onCreate(savedInstanceState);

        Log.d(Const.LOG_TAG, "Launching the initial setup activity");

        // Here we must already get the Device Owner permissions
        // So install the required certificates
        CertInstaller.installCertificatesFromAssets(this);

        binding = DataBindingUtil.setContentView(this, R.layout.activity_initial_setup);
        binding.setMessage(getString(R.string.initializing_mdm));
        binding.setLoading(true);
    }

    @Override
    protected void onResume() {
        super.onResume();

        settingsHelper = SettingsHelper.getInstance(this);
        settingsHelper.setAppStartTime(System.currentTimeMillis());

        if (!configuring) {
            configuring = true;
            configUpdater = new ConfigUpdater();
            configUpdater.setLoadOnly(true);
            updateConfig();
        }
    }

    private void updateConfig() {
        configUpdater.updateConfig(this, this, true);
    }

    @Override
    public void onConfigUpdateStart() {
        Log.d(Const.LOG_TAG, "Initial setup activity: onConfigUpdateStart");
    }

    @Override
    public void onConfigUpdateServerError(String errorText) {
        Log.d(Const.LOG_TAG, "Initial setup activity: onConfigUpdateServerError");
        displayError(getString(R.string.dialog_server_error_title, concatenateServerUrl(settingsHelper.getBaseUrl(), settingsHelper.getServerProject())), errorText);
    }

    @Override
    public void onConfigUpdateNetworkError(String errorText) {
        Log.d(Const.LOG_TAG, "Initial setup activity: onConfigUpdateNetworkError");
        displayError(getString(R.string.dialog_network_error_title, concatenateServerUrl(settingsHelper.getBaseUrl(), settingsHelper.getServerProject())), errorText);
    }

    @Override
    public void onConfigLoaded() {
        // Set Qurity MDM as the default launcher if required
        final ServerConfig config = settingsHelper.getConfig();
        if (config != null) {
            // Device owner should be already granted, so we grant requested permissions early
            boolean deviceOwner = Utils.isDeviceOwner(this);
            Log.d(Const.LOG_TAG, "Device Owner: " + deviceOwner);
            StorageHelper.storageContext(this).getSharedPreferences( Const.PREFERENCES, MODE_PRIVATE ).edit()
                    .putInt(Const.PREFERENCES_DEVICE_OWNER, deviceOwner ?
                            Const.PREFERENCES_ON : Const.PREFERENCES_OFF).commit();
            if (deviceOwner) {
                Utils.autoGrantRequestedPermissions(this, getPackageName(), config.getAppPermissions(), true);
            }

            if (Utils.isDeviceOwner(this) &&
                    (config.getRunDefaultLauncher() == null || !config.getRunDefaultLauncher())) {
                // As per the documentation, setting the default preferred activity should not be done on the main thread
                new BackgroundRunner<Void, Void, Void>() {
                    @Override
                    protected Void doInBackground(Void... voids) {
                        Utils.setDefaultLauncher(InitialSetupActivity.this);
                        return null;
                    }

                    @Override
                    protected void onPostExecute(Void v) {
                        completeConfig(settingsHelper);
                    }
                }.execute();
                return;
            } else {
                // Qurity MDM works with default system launcher
                // Run services here
                // TODO: permissions required for watchdog services are not yet granted
                // so watchdog services are not being started at this point.
                // Perhaps we need to request these permissions at this step?
                Log.d(Const.LOG_TAG, "Working in background, starting services and installing apps");
                ServiceHelper.startServices(InitialSetupActivity.this);
            }
        }
        completeConfig(settingsHelper);
    }

    private void completeConfig(final SettingsHelper settingsHelper) {
        configuring = false;
        if (settingsHelper.getConfig() != null) {
            try {
                Utils.applyEarlyNonInteractivePolicies(this, settingsHelper.getConfig());
            } catch (Exception e) {
                e.printStackTrace();
            }
        }

        settingsHelper.setIntegratedProvisioningFlow(true);

        Log.d(Const.LOG_TAG, "Initial setup activity: setup completed");
        setResult(RESULT_OK);
        finish();
    }

    private void displayError(String message, String detailsText) {
        try {
            new AlertDialog.Builder(this, R.style.QmdmBrandDialog)
                    .setMessage(message)
                    .setNeutralButton(R.string.main_activity_details, (dialogInterface, i) -> details(detailsText))
                    .setNegativeButton(R.string.main_activity_wifi, (dialogInterface, i) -> openWiFiSettings())
                    .setPositiveButton(R.string.main_activity_repeat, (dialogInterface, i) -> updateConfig())
                    .create()
                    .show();
        } catch (/*BadToken*/Exception e) {
            // Fatal Exception: android.view.WindowManager$BadTokenException
            // Unable to add window -- token android.os.BinderProxy@4a95f1c is not valid; is your activity running?
            // Shouldn't we reset the device here to avoid hanging up?
            e.printStackTrace();
        }
    }

    private void details(String detailsText) {
        configuring = false;
        ErrorDetailsActivity.display(this, detailsText, true);
    }

    private void openWiFiSettings() {
        configuring = false;
        try {
            startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS));
        } catch (Exception e) {
            e.printStackTrace();
            Toast.makeText(this, e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void abort() {
        // Factory reset!!!
        if (!Utils.factoryReset(this)) {
            RemoteLogger.log(this, Const.LOG_WARN, "Device reset failed");
        }
        setResult(RESULT_CANCELED);
        finish();
    }

    @Override
    public void onPoliciesUpdated() {
        // Not used in early setup
    }

    @Override
    public void onFileDownloading(RemoteFile remoteFile) {
        // Not used in early setup
    }

    @Override
    public void onDownloadProgress(int progress, long total, long current) {
        // Not used in early setup
    }

    @Override
    public void onFileDownloadError(RemoteFile remoteFile) {
        // Not used in early setup
    }

    @Override
    public void onAppUpdateStart() {
        // Not used in early setup
    }

    @Override
    public void onAppRemoving(Application application) {
        // Not used in early setup
    }

    @Override
    public void onAppDownloading(Application application) {
        // Not used in early setup
    }

    @Override
    public void onAppInstalling(Application application) {
        // Not used in early setup
    }

    @Override
    public void onAppDownloadError(Application application) {
        // Not used in early setup
    }

    @Override
    public void onAppInstallError(String packageName) {
        // Not used in early setup
    }

    @Override
    public void onAppInstallComplete(String packageName) {
        // Not used in early setup
    }

    @Override
    public void onConfigUpdateComplete() {
        // Not used in early setup
    }

    @Override
    public void onAllAppInstallComplete() {
        // Not used in early setup
    }
}
