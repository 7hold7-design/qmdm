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

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.databinding.DataBindingUtil;

import kz.qurity.mdm.launcher.Const;
import kz.qurity.mdm.launcher.R;
import kz.qurity.mdm.launcher.databinding.ActivityErrorDetailsBinding;
import kz.qurity.mdm.launcher.util.RemoteLogger;
import kz.qurity.mdm.launcher.util.Utils;

public class ErrorDetailsActivity extends AppCompatActivity {
    private ActivityErrorDetailsBinding binding;

    public static final String MESSAGE = "MESSAGE";
    public static final String RESET_ENABLED = "RESET_ENABLED";

    public static void display(Activity parent, String message, boolean resetEnabled) {
        Intent intent = new Intent(parent, ErrorDetailsActivity.class);
        intent.putExtra(MESSAGE, message);
        intent.putExtra(RESET_ENABLED, resetEnabled);
        parent.startActivity(intent);
    }

    @Override
    protected void onCreate( Bundle savedInstanceState ) {
        super.onCreate(savedInstanceState);
        binding = DataBindingUtil.setContentView(this, R.layout.activity_error_details);

        Intent intent = getIntent();
        boolean resetEnabled = intent.getBooleanExtra(RESET_ENABLED, false);
        binding.resetButton.setVisibility(resetEnabled ? View.VISIBLE : View.GONE);

        String message = intent.getStringExtra(MESSAGE);
        binding.message.setText(message);
    }

    public void resetClicked(View view) {
        // Factory reset!!!
        if (!Utils.factoryReset(this)) {
            RemoteLogger.log(this, Const.LOG_WARN, "Device reset failed");
        }
        finish();
    }

    public void closeClicked(View view) {
        finish();
    }
}
