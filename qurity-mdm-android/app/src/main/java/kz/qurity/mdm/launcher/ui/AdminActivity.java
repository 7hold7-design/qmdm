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

package kz.qurity.mdm.launcher.ui;

import android.app.Dialog;
import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.os.Bundle;
import android.os.UserManager;
import android.service.autofill.SaveInfo;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.databinding.DataBindingUtil;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import kz.qurity.mdm.launcher.BuildConfig;
import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.R;
import kz.qurity.mdm.launcher.databinding.ActivityAdminBinding;
import kz.qurity.mdm.launcher.helper.AdminPasswordManager;
import kz.qurity.mdm.launcher.helper.AdminTotpManager;
import kz.qurity.mdm.launcher.helper.AdminTotpStore;
import kz.qurity.mdm.launcher.util.TotpPolicy;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import java.security.SecureRandom;
import kz.qurity.mdm.launcher.helper.CryptoHelper;
import kz.qurity.mdm.launcher.helper.DialogStyleHelper;
import kz.qurity.mdm.launcher.helper.OfflinePasswordStore;
import kz.qurity.mdm.launcher.helper.SettingsHelper;
import kz.qurity.mdm.launcher.helper.ThemeHelper;
import kz.qurity.mdm.launcher.json.ServerConfig;
import kz.qurity.mdm.launcher.pro.ProUtils;
import kz.qurity.mdm.launcher.server.ServerServiceKeeper;
import kz.qurity.mdm.launcher.util.AppInfo;
import kz.qurity.mdm.launcher.util.LegacyUtils;
import kz.qurity.mdm.launcher.util.PushNotificationMqttWrapper;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.StorageHelper;
import kz.qurity.mdm.launcher.util.Utils;


public class AdminActivity extends BaseActivity {

    private static final String KEY_APP_INFO = "info";
    private SettingsHelper settingsHelper;

    @Nullable
    public static AppInfo getAppInfo(Intent intent){
        if (intent == null){
            return null;
        }
        return intent.getParcelableExtra(KEY_APP_INFO);
    }

    ActivityAdminBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        binding = DataBindingUtil.setContentView(this, R.layout.activity_admin);
        binding.toolbar.setNavigationOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        binding.toolbar.setTitle(ProUtils.getAppName(this));
        binding.toolbar.setSubtitle(ProUtils.getCopyright(this));

        // If QR code doesn't contain "android.app.extra.PROVISIONING_LEAVE_ALL_SYSTEM_APPS_ENABLED":true
        // the system launcher is turned off, so it's not possible to exit and we must hide the exit button
        // Currently the QR code contains this parameter, so the button is always visible
        //binding.systemLauncherButton.setVisibility(Utils.isDeviceOwner(this) ? View.GONE : View.VISIBLE);

        settingsHelper = SettingsHelper.getInstance( this );
        binding.deviceId.setText(settingsHelper.getDeviceId());
        binding.deviceId.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                createAndShowInfoDialog();
            }
        });

        setupThemeSwitch();
    }

    /**
     * Переключатель темы (plan-ui-revamp.md §14). Тема по умолчанию — тёмная;
     * светлая включается только здесь. Выбор хранится несекретно ({@link ThemeHelper}).
     */
    private void setupThemeSwitch() {
        if (binding.themeSwitch == null) {
            return;
        }
        binding.themeSwitch.setChecked(ThemeHelper.isDark(this));
        binding.themeSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
            // Идемпотентность (2026-12-13): система восстанавливает сохранённое состояние
            // переключателя при пересоздании активности (смена uiMode). Если восстановленное
            // значение совпадает с уже сохранённым выбором — это НЕ действие пользователя, и
            // реагировать нельзя, иначе повторный setDefaultNightMode() откатывает выбор
            // (переключатель «не срабатывает» с первого нажатия).
            if (isChecked == ThemeHelper.isDark(this)) {
                return;
            }
            ThemeHelper.setDark(this, isChecked);
            AppCompatDelegate.setDefaultNightMode(isChecked
                    ? AppCompatDelegate.MODE_NIGHT_YES
                    : AppCompatDelegate.MODE_NIGHT_NO);
        });
    }

    @Override
    protected void onPause() {
        super.onPause();

        if (progressDialog != null) {
            progressDialog.dismiss();
            progressDialog = null;
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        if (progressDialog != null) {
            progressDialog.dismiss();
            progressDialog = null;
        }
    }

    public void changeDeviceId(View view) {
        dismissDialog(enterDeviceIdDialog);
        createAndShowEnterDeviceIdDialog(false, settingsHelper.getDeviceId());
    }

    public void changeServerUrl(View view) {
        dismissDialog(enterServerDialog);
        createAndShowServerDialog(false, settingsHelper.getBaseUrl(), settingsHelper.getServerProject());
    }

    public void allowSettings(View view) {
        LocalBroadcastManager.getInstance( this ).sendBroadcast( new Intent( Const.ACTION_ENABLE_SETTINGS ) );
        Toast.makeText(this, R.string.settings_allowed, Toast.LENGTH_LONG).show();
        startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));
        //finish();
    }

    public void clearRestrictions(View view) {
        String restrictions =
                UserManager.DISALLOW_SAFE_BOOT + "," +
                UserManager.DISALLOW_USB_FILE_TRANSFER + "," +
                UserManager.DISALLOW_MOUNT_PHYSICAL_MEDIA + "," +
                UserManager.DISALLOW_CONFIG_BRIGHTNESS + "," +
                UserManager.DISALLOW_CONFIG_SCREEN_TIMEOUT + "," +
                UserManager.DISALLOW_ADJUST_VOLUME;
        if (settingsHelper.getConfig() != null && settingsHelper.getConfig().getRestrictions() != null) {
            restrictions = "," + settingsHelper.getConfig().getRestrictions();
        }
        Utils.unlockUserRestrictions(this, restrictions);
        Utils.disableScreenshots(false, this);
        // Дополнительно снимаем экран блокировки (если открыт): локально гасим флаг lock,
        // иначе MainActivity покажет его снова сразу после закрытия.
        LockActivity.requestCloseFromAdmin(this);
        RemoteLogger.log(this, Const.LOG_INFO, "Admin: lock screen dismissed along with restrictions");
        LocalBroadcastManager.getInstance( this ).sendBroadcast( new Intent( Const.ACTION_PERMISSIVE_MODE ) );
        LocalBroadcastManager.getInstance( this ).sendBroadcast( new Intent( Const.ACTION_STOP_CONTROL ) );
        Toast.makeText(this, R.string.permissive_mode_enabled, Toast.LENGTH_LONG).show();
        //finish();
    }
    @Override
    protected void updateSettingsFromQr(String qrcode) {
        super.updateSettingsFromQr(qrcode);
        dismissDialog(enterServerDialog);
        dismissDialog(enterDeviceIdDialog);
        binding.deviceId.setText(settingsHelper.getDeviceId());
    }

    public void saveServerUrl(View view ) {
        if (saveServerUrlBase()) {
            ServerServiceKeeper.resetServices();
            String pushOptions = null;
            if (settingsHelper != null && settingsHelper.getConfig() != null) {
                pushOptions = settingsHelper.getConfig().getPushOptions();
            }
            if (BuildConfig.ENABLE_PUSH && pushOptions != null && (pushOptions.equals(ServerConfig.PUSH_OPTIONS_MQTT_WORKER)
                    || pushOptions.equals(ServerConfig.PUSH_OPTIONS_MQTT_ALARM))) {
                PushNotificationMqttWrapper.getInstance().disconnect(this);
            }
            updateConfig(view);
        }
    }

    public void saveDeviceId(View view ) {
        String deviceId = enterDeviceIdDialogBinding.deviceId.getText().toString();
        if ( "".equals( deviceId ) ) {
            return;
        } else {
            settingsHelper.setDeviceId( deviceId );
            enterDeviceIdDialogBinding.setError( false );

            dismissDialog(enterDeviceIdDialog);

            Log.i(Const.LOG_TAG, "saveDeviceId(): calling updateConfig()");
            updateConfig(view);
        }
    }

    public void updateConfig( View view ) {
        LocalBroadcastManager.getInstance( this ).
                sendBroadcast( new Intent( Const.ACTION_UPDATE_CONFIGURATION ) );
        finish();
    }

    public void resetPermissions(View view) {
        LocalBroadcastManager.getInstance(this).sendBroadcast(new Intent(Const.ACTION_ENABLE_SETTINGS));
        SharedPreferences preferences = StorageHelper.storageContext(this)
                .getSharedPreferences( Const.PREFERENCES, MODE_PRIVATE );
        SharedPreferences.Editor editor = preferences.edit();
        editor.remove(Const.PREFERENCES_UNKNOWN_SOURCES);
        editor.remove(Const.PREFERENCES_ADMINISTRATOR);
        editor.remove(Const.PREFERENCES_ACCESSIBILITY_SERVICE);
        editor.remove(Const.PREFERENCES_OVERLAY);
        editor.remove(Const.PREFERENCES_USAGE_STATISTICS);
        editor.remove(Const.PREFERENCES_DEVICE_OWNER);
        editor.remove(Const.PREFERENCES_MIUI_PERMISSIONS);
        editor.remove(Const.PREFERENCES_MIUI_OPTIMIZATION);
        editor.remove(Const.PREFERENCES_DEVICE_OWNER);
        editor.commit();
        RemoteLogger.log(this, Const.LOG_INFO, "Reset saved permissions state, will be refreshed at next start");
        Toast.makeText(this, R.string.permissions_reset_hint, Toast.LENGTH_LONG).show();
    }


    public void resetNetworkPolicy(View view) {
        ServerConfig config = settingsHelper.getConfig();
        if (config != null) {
            config.setWifi(null);
            config.setMobileData(null);
            settingsHelper.updateConfig(config);
        }
        RemoteLogger.log(this, Const.LOG_INFO, "Network policies are cleared");
        Toast.makeText(this, R.string.admin_reset_network_hint, Toast.LENGTH_LONG).show();
    }

    public void reboot(View view) {
        ComponentName deviceAdmin = LegacyUtils.getAdminComponentName(this);
        DevicePolicyManager devicePolicyManager = (DevicePolicyManager) getSystemService(Context.DEVICE_POLICY_SERVICE);
        try {
            devicePolicyManager.reboot(deviceAdmin);

        } catch (Exception e) {
            Toast.makeText(this, R.string.reboot_failed, Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Локальный сброс до заводских настроек (НЕОБРАТИМАЯ операция).
     *
     * <p>Требует явного подтверждения: пользователь обязан ввести подтверждающее слово
     * (см. {@code R.string.factory_reset_confirm_word}), кнопка «Стереть» заблокирована
     * до точного совпадения. Выполняется локально ({@link Utils#factoryReset}) — сеть
     * не требуется; для необратимого действия (правило {@code 04-security-mdm.md} §3)
     * событие логируется. Секретов в лог не попадает.
     */
    public void factoryReset(View view) {
        final Dialog dialog = DialogStyleHelper.createBranded(this);
        DialogStyleHelper.applyRoundedWindow(dialog);
        View content = LayoutInflater.from(this).inflate(R.layout.dialog_confirm_reset, null, false);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(content);

        final EditText input = content.findViewById(R.id.confirmInput);
        final Button confirm = content.findViewById(R.id.confirmButton);
        Button cancel = content.findViewById(R.id.cancelButton);
        final String word = getString(R.string.factory_reset_confirm_word);

        confirm.setEnabled(false);
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                confirm.setEnabled(s != null && word.equals(s.toString().trim()));
            }
        });

        confirm.setOnClickListener(v -> {
            dialog.dismiss();
            RemoteLogger.log(AdminActivity.this, Const.LOG_WARN,
                    "Factory reset requested from the local admin panel");
            if (!Utils.factoryReset(AdminActivity.this)) {
                Toast.makeText(AdminActivity.this, R.string.factory_reset_failed, Toast.LENGTH_LONG).show();
                RemoteLogger.log(AdminActivity.this, Const.LOG_WARN,
                        "Factory reset failed (device owner rights required)");
            }
        });
        cancel.setOnClickListener(v -> dialog.dismiss());

        try {
            dialog.show();
            // Ширину окна задаём ПОСЛЕ show(): setContentView/installDecor перезаписывают атрибуты
            // окна, поэтому ширина, назначенная раньше, теряется (иначе длинный заголовок/подпись
            // кнопки выходят за границы панели — дефект «текст заезжает за окно», 2026-12-22).
            DialogStyleHelper.applyDialogWidth(this, dialog);
        } catch (Exception e) {
            RemoteLogger.log(AdminActivity.this, Const.LOG_WARN,
                    "Failed to show factory reset dialog: " + e.getMessage());
        }
    }

    /**
     * Смена ЛОКАЛЬНОГО (офлайн) пароля администратора — «override» модели гибрид A+B
     * (см. {@link AdminPasswordManager}). Онлайн-пароль задаётся в панели и имеет приоритет.
     *
     * <p>Текущий пароль проверяется по той же модели (онлайн → override → производный).
     * Новый хеш хранится зашифрованно ({@link OfflinePasswordStore}); «Сбросить к значению
     * по умолчанию» удаляет override. Значения паролей/хешей не логируются.
     */
    public void changeLocalPassword(View view) {
        final Dialog dialog = DialogStyleHelper.createBranded(this);
        DialogStyleHelper.applyRoundedWindow(dialog);
        View content = LayoutInflater.from(this).inflate(R.layout.dialog_change_password, null, false);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(content);

        final EditText current = content.findViewById(R.id.currentPassword);
        final EditText next = content.findViewById(R.id.newPassword);
        Button save = content.findViewById(R.id.saveButton);
        Button clear = content.findViewById(R.id.clearButton);
        Button cancel = content.findViewById(R.id.cancelButton);

        save.setOnClickListener(v -> {
            if (!AdminPasswordManager.verify(AdminActivity.this, current.getText().toString())) {
                Toast.makeText(AdminActivity.this, R.string.change_password_error, Toast.LENGTH_LONG).show();
                return;
            }
            String newValue = next.getText().toString();
            if (newValue.trim().isEmpty()) {
                return;
            }
            boolean saved = OfflinePasswordStore.getInstance(AdminActivity.this)
                    .setOverrideHash(CryptoHelper.getSha256String(newValue));
            if (saved) {
                dialog.dismiss();
                Toast.makeText(AdminActivity.this, R.string.change_password_saved, Toast.LENGTH_LONG).show();
                RemoteLogger.log(AdminActivity.this, Const.LOG_INFO, "Local admin password changed");
            }
        });
        clear.setOnClickListener(v -> {
            if (!AdminPasswordManager.verify(AdminActivity.this, current.getText().toString())) {
                Toast.makeText(AdminActivity.this, R.string.change_password_error, Toast.LENGTH_LONG).show();
                return;
            }
            OfflinePasswordStore.getInstance(AdminActivity.this).clear();
            dialog.dismiss();
            Toast.makeText(AdminActivity.this, R.string.change_password_cleared, Toast.LENGTH_LONG).show();
            RemoteLogger.log(AdminActivity.this, Const.LOG_INFO, "Local admin password reset to default");
        });
        cancel.setOnClickListener(v -> dialog.dismiss());

        try {
            dialog.show();
        } catch (Exception e) {
            RemoteLogger.log(AdminActivity.this, Const.LOG_WARN,
                    "Failed to show change password dialog: " + e.getMessage());
        }
    }

    /**
     * Второй фактор (TOTP, RFC 6238): включение (QR + подтверждение кодом + одноразовый код
     * восстановления) либо отключение (действующий код TOTP или код восстановления).
     * Коды, секрет и QR никогда не логируются.
     */
    public void manageAdminTotp(View view) {
        if (AdminTotpManager.isEnabled(this)) {
            showTotpDisableDialog();
        } else {
            showTotpEnrollDialog();
        }
    }

    /** Диалог отключения второго фактора. */
    private void showTotpDisableDialog() {
        try {
            final Dialog dialog = DialogStyleHelper.createBranded(this);
            DialogStyleHelper.applyRoundedWindow(dialog);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            final View content = LayoutInflater.from(this).inflate(R.layout.dialog_enter_totp, null, false);
            dialog.setContentView(content);
            applySecureFlag(dialog);

            TextView title = content.findViewById(R.id.totpTitle);
            if (title != null) {
                title.setText(R.string.admin_totp_recovery_prompt);
            }
            TextView hint = content.findViewById(R.id.totpTimeHint);
            if (hint != null) {
                hint.setVisibility(View.GONE);
            }
            final EditText input = content.findViewById(R.id.totpCode);
            Button confirm = content.findViewById(R.id.loginButton);
            Button cancel = content.findViewById(R.id.cancelButton);
            if (confirm != null) {
                confirm.setText(R.string.admin_totp_disable);
                confirm.setOnClickListener(v -> {
                    String code = input == null ? "" : input.getText().toString();
                    boolean disabled = AdminTotpManager.disableByRecoveryCode(AdminActivity.this, code);
                    if (!disabled) {
                        // Разрешаем и действующий код TOTP: администратор уже в панели, телефон у него.
                        AdminTotpManager.Status status = AdminTotpManager.verifyStepUp(
                                AdminActivity.this, code, System.currentTimeMillis());
                        if (status == AdminTotpManager.Status.OK) {
                            AdminTotpManager.disable(AdminActivity.this);
                            disabled = true;
                        }
                    }
                    if (disabled) {
                        dialog.dismiss();
                        Toast.makeText(AdminActivity.this, R.string.admin_totp_disabled,
                                Toast.LENGTH_LONG).show();
                        AdminTotpManager.logEvent(AdminActivity.this, "disabled");
                    } else {
                        TextView error = content.findViewById(R.id.totpError);
                        if (error != null) {
                            error.setVisibility(View.VISIBLE);
                        }
                    }
                });
            }
            if (cancel != null) {
                cancel.setOnClickListener(v -> dialog.dismiss());
            }
            dialog.show();
        } catch (Exception e) {
            RemoteLogger.log(AdminActivity.this, Const.LOG_WARN,
                    "Failed to show TOTP disable dialog: " + e.getMessage());
        }
    }

    /** Запрет съёмки содержимого диалога (скриншоты, удалённая поддержка G10, REMOTE_SCREENSHOT). */
    private void applySecureFlag(Dialog dialog) {
        try {
            if (dialog != null && dialog.getWindow() != null) {
                dialog.getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE,
                        WindowManager.LayoutParams.FLAG_SECURE);
            }
        } catch (Exception ignored) {
        }
    }
    /** Диалог включения второго фактора: QR, Base32 для ручного ввода, подтверждение кодом. */
    private void showTotpEnrollDialog() {
        try {
            final SecureRandom random = new SecureRandom();
            final Dialog dialog = DialogStyleHelper.createBranded(this);
            DialogStyleHelper.applyRoundedWindow(dialog);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            final View content = LayoutInflater.from(this).inflate(R.layout.dialog_totp_enroll, null, false);
            dialog.setContentView(content);
            applySecureFlag(dialog);

            final CheckBox compat = content.findViewById(R.id.compatSha1);
            final ImageView qrImage = content.findViewById(R.id.qrImage);
            final TextView secretText = content.findViewById(R.id.secretText);
            final EditText codeInput = content.findViewById(R.id.confirmCode);
            final TextView error = content.findViewById(R.id.enrollError);
            final String[] secret = new String[1];
            final String[] recovery = new String[]{TotpPolicy.generateRecoveryCode(random)};

            Runnable regenerate = () -> {
                TotpPolicy.Algorithm algorithm = (compat != null && compat.isChecked())
                        ? TotpPolicy.Algorithm.SHA1 : TotpPolicy.Algorithm.SHA256;
                secret[0] = TotpPolicy.generateSecret(algorithm, random);
                if (secretText != null) {
                    secretText.setText(getString(R.string.admin_totp_secret_label, secret[0]));
                }
                if (qrImage != null) {
                    Bitmap bitmap = buildQrBitmap(TotpPolicy.otpauthUri("Qurity MDM", deviceLabel(),
                            secret[0], algorithm, TotpPolicy.DIGITS, TotpPolicy.STEP_SECONDS));
                    if (bitmap != null) {
                        qrImage.setImageBitmap(bitmap);
                    } else {
                        Toast.makeText(AdminActivity.this, R.string.admin_totp_qr_failed,
                                Toast.LENGTH_LONG).show();
                    }
                }
            };
            regenerate.run();
            if (compat != null) {
                compat.setOnCheckedChangeListener((buttonView, isChecked) -> regenerate.run());
            }

            Button enable = content.findViewById(R.id.enableButton);
            if (enable != null) {
                enable.setOnClickListener(v -> {
                    TotpPolicy.Algorithm algorithm = (compat != null && compat.isChecked())
                            ? TotpPolicy.Algorithm.SHA1 : TotpPolicy.Algorithm.SHA256;
                    String code = codeInput == null ? "" : codeInput.getText().toString();
                    if (!AdminTotpManager.verifyPending(secret[0], algorithm, code, System.currentTimeMillis())) {
                        if (error != null) {
                            error.setVisibility(View.VISIBLE);
                        }
                        return;
                    }
                    if (!AdminTotpManager.enable(AdminActivity.this, secret[0], algorithm, recovery[0])) {
                        Toast.makeText(AdminActivity.this, R.string.admin_totp_not_enabled,
                                Toast.LENGTH_LONG).show();
                        return;
                    }
                    dialog.dismiss();
                    Toast.makeText(AdminActivity.this, R.string.admin_totp_enabled,
                            Toast.LENGTH_LONG).show();
                    // В лог — только факт и режим хранения, без секрета и кодов.
                    AdminTotpManager.logEvent(AdminActivity.this, "enabled ("
                            + algorithm.otpauthName + ", " + AdminTotpManager.mode(AdminActivity.this) + ")");
                    showRecoveryCodeDialog(recovery[0]);
                });
            }
            Button cancel = content.findViewById(R.id.cancelButton);
            if (cancel != null) {
                cancel.setOnClickListener(v -> dialog.dismiss());
            }
            dialog.show();
        } catch (Exception e) {
            RemoteLogger.log(AdminActivity.this, Const.LOG_WARN,
                    "Failed to show TOTP enroll dialog: " + e.getMessage());
        }
    }
    /** Показывает одноразовый код восстановления (единственный раз, при включении). */
    private void showRecoveryCodeDialog(String recoveryCode) {
        try {
            AlertDialog dialog = new AlertDialog.Builder(this, R.style.QmdmBrandDialog)
                    .setTitle(R.string.admin_totp_recovery_title)
                    .setMessage(getString(R.string.admin_totp_recovery_message, recoveryCode))
                    .setPositiveButton(R.string.admin_totp_ok_button, null)
                    .create();
            applySecureFlag(dialog);
            dialog.show();
        } catch (Exception e) {
            RemoteLogger.log(AdminActivity.this, Const.LOG_WARN,
                    "Failed to show TOTP recovery dialog: " + e.getMessage());
        }
    }

    /** QR-код содержимого (otpauth-URI). Прямой вызов zxing — без рефлексии, keep-правил не требует. */
    @Nullable
    private Bitmap buildQrBitmap(String content) {
        try {
            BitMatrix matrix = new MultiFormatWriter().encode(content, BarcodeFormat.QR_CODE, 480, 480);
            int width = matrix.getWidth();
            int height = matrix.getHeight();
            int[] pixels = new int[width * height];
            for (int y = 0; y < height; y++) {
                int offset = y * width;
                for (int x = 0; x < width; x++) {
                    pixels[offset + x] = matrix.get(x, y) ? 0xFF000000 : 0xFFFFFFFF;
                }
            }
            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height);
            return bitmap;
        } catch (Exception e) {
            RemoteLogger.log(AdminActivity.this, Const.LOG_WARN,
                    "Failed to build TOTP QR: " + e.getClass().getSimpleName());
            return null;
        }
    }

    /** Подпись устройства для otpauth-URI (deviceId, иначе версия приложения). */
    private String deviceLabel() {
        try {
            String deviceId = SettingsHelper.getInstance(this).getDeviceId();
            if (deviceId != null && !deviceId.trim().isEmpty()) {
                return deviceId.trim();
            }
        } catch (Exception ignored) {
        }
        return BuildConfig.VERSION_NAME;
    }
}
