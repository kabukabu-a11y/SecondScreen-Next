/* Copyright 2015 Braden Farmer
 * Copyright 2026 kabukabu (fork UI refactor)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.farmerbb.secondscreen.activity;

import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.Preference.OnPreferenceClickListener;
import android.preference.PreferenceActivity;
import android.preference.PreferenceCategory;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.Window;

import com.farmerbb.secondscreen.R;
import com.farmerbb.secondscreen.ui.ModernQuickActionsDialog;
import com.farmerbb.secondscreen.ui.QuickActionsEngine;
import com.farmerbb.secondscreen.util.PluginBundleManagerQuickActions;
import com.farmerbb.secondscreen.util.U;

// Quick Actions entry point for notifications, shortcuts, and Tasker plugin config.
// When launched interactively from the app/notification/shortcut, hosts the modern
// MEMC-aligned bottom sheet (ModernQuickActionsDialog) instead of legacy AlertDialogs.
public final class TaskerQuickActionsActivity extends PreferenceActivity implements
        OnPreferenceClickListener,
        SharedPreferences.OnSharedPreferenceChangeListener {

    boolean launchShortcut = false;
    boolean launchedFromApp = false;

    @SuppressWarnings("deprecation")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Intent quickLaunchIntent = getIntent();
        String key = "Null";
        String value = "Null";
        if (quickLaunchIntent != null
                && quickLaunchIntent.getStringExtra(U.KEY) != null
                && quickLaunchIntent.getStringExtra(U.VALUE) != null) {
            key = quickLaunchIntent.getStringExtra(U.KEY);
            value = quickLaunchIntent.getStringExtra(U.VALUE);
            launchShortcut = true;
        }
        if (quickLaunchIntent != null && quickLaunchIntent.getBooleanExtra("launched-from-app", false))
            launchedFromApp = true;

        if (launchedFromApp && !launchShortcut) {
            setTheme(android.R.style.Theme_Translucent_NoTitleBar);
            requestWindowFeature(Window.FEATURE_NO_TITLE);
        }

        super.onCreate(savedInstanceState);

        U.closeNotificationDrawer(this);

        SharedPreferences prefMain = U.getPrefMain(this);
        if (!prefMain.getBoolean("first-run", false)) {
            finish();
        } else if (launchShortcut) {
            if ("lock_device".equals(key)) {
                QuickActionsEngine.lockDevice(this);
                finish();
            } else if ("turn_off".equals(key)) {
                QuickActionsEngine.runResetSettings(this);
                finish();
            } else if (!"Null".equals(key) && !"Null".equals(value)) {
                QuickActionsEngine.runQuickAction(this, key, value, true);
                finish();
            } else {
                finish();
            }
        } else if (launchedFromApp) {
            if (getWindow() != null)
                getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            setContentView(new View(this));
            ModernQuickActionsDialog.show(this, null, () -> {
                if (!isFinishing()) finish();
            });
        } else {
            // Tasker / launcher shortcut creation picker
            setTitle(getResources().getStringArray(R.array.pref_notification_action_list)[1]);
            addPreferencesFromResource(R.xml.quick_actions_preferences);
            com.farmerbb.secondscreen.ui.ModernDialogs.stylePreferenceScreen(this, getPreferenceScreen(), getListView());

            if (prefMain.getBoolean("landscape", false)) {
                ListPreference size = (ListPreference) findPreference("temp_size");
                if (size != null)
                    size.setEntryValues(R.array.pref_resolution_list_values_landscape);
            }

            Preference lockPref = findPreference("lock_device");
            if (lockPref != null) {
                lockPref.setTitle(getResources().getStringArray(R.array.pref_notification_action_list)[2]);
                lockPref.setOnPreferenceClickListener(this);
            }

            Preference turnOffPref = findPreference("turn_off");
            if (turnOffPref != null)
                turnOffPref.setOnPreferenceClickListener(this);

            if (!U.canEnableOverscan()) disablePreference("temp_overscan");
            if (!U.canEnableImmersiveMode()) disablePreference("temp_immersive_new");
            if (!U.canEnableFreeform(this)) disablePreference("temp_freeform");
            if (U.getChromePackageName(this) == null) disablePreference("temp_chrome");
            if (U.isInNonRootMode(this)) {
                disablePreference("temp_hdmi_rotation");
                disablePreference("temp_chrome");
                disablePreference("temp_freeform");
            }
        }
    }

    @SuppressWarnings("deprecation")
    @Override
    protected void onResume() {
        super.onResume();
        if (!launchedFromApp && !launchShortcut)
            PreferenceManager.getDefaultSharedPreferences(this).registerOnSharedPreferenceChangeListener(this);
    }

    @SuppressWarnings("deprecation")
    @Override
    protected void onPause() {
        super.onPause();
        if (!launchedFromApp && !launchShortcut) {
            PreferenceManager.getDefaultSharedPreferences(this).unregisterOnSharedPreferenceChangeListener(this);

            SharedPreferences prefNew = U.getPrefNew(this);
            SharedPreferences.Editor prefNewEditor = prefNew.edit();
            prefNewEditor.putString("temp_immersive_new", "Null");
            prefNewEditor.putString("temp_overscan", "Null");
            prefNewEditor.putString("temp_chrome", "Null");
            prefNewEditor.putString("temp_backlight_off", "Null");
            prefNewEditor.putString("temp_vibration_off", "Null");
            prefNewEditor.putString("temp_size", "Null");
            prefNewEditor.putString("temp_density", "Null");
            prefNewEditor.putString("temp_rotation_lock_new", "Null");
            prefNewEditor.putString("temp_freeform", "Null");
            prefNewEditor.putString("temp_hdmi_rotation", "Null");
            prefNewEditor.putString("temp_screen_timeout", "Null");
            prefNewEditor.apply();
        }
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences, String key) {
        if (key == null) return;
        doStuff(key, sharedPreferences.getString(key, "Null"));
    }

    private void doStuff(String key, String value) {
        PackageManager pm = getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(Intent.CATEGORY_HOME);
        i.addCategory(Intent.CATEGORY_DEFAULT);

        final ResolveInfo mInfo = pm.resolveActivity(i, 0);
        try {
            if (mInfo != null && mInfo.activityInfo.applicationInfo.packageName.equals(getCallingPackage()))
                doLauncherStuff(key, value);
            else
                doTaskerStuff(key, value);
        } catch (NullPointerException e) {
            finish();
        }
    }

    private void doLauncherStuff(String key, String value) {
        Intent shortcutIntent = new Intent(this, TaskerQuickActionsActivity.class);
        shortcutIntent.setAction(Intent.ACTION_MAIN);
        shortcutIntent.putExtra(U.KEY, key);
        shortcutIntent.putExtra(U.VALUE, value);
        shortcutIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        Intent.ShortcutIconResource iconResource = Intent.ShortcutIconResource.fromContext(this, R.mipmap.ic_launcher);

        Intent resultIntent = new Intent();
        resultIntent.putExtra(Intent.EXTRA_SHORTCUT_INTENT, shortcutIntent);
        resultIntent.putExtra(Intent.EXTRA_SHORTCUT_ICON_RESOURCE, iconResource);
        resultIntent.putExtra(Intent.EXTRA_SHORTCUT_NAME, U.generateBlurb(this, key, value, false));
        setResult(RESULT_OK, resultIntent);
        finish();
    }

    private void doTaskerStuff(String key, String value) {
        final Intent resultIntent = new Intent();
        final Bundle resultBundle = PluginBundleManagerQuickActions.generateBundle(this, key, value);
        resultIntent.putExtra(com.twofortyfouram.locale.api.Intent.EXTRA_BUNDLE, resultBundle);
        resultIntent.putExtra(com.twofortyfouram.locale.api.Intent.EXTRA_STRING_BLURB, U.generateBlurb(this, key, value, false));
        setResult(RESULT_OK, resultIntent);
        finish();
    }

    @Override
    public boolean onPreferenceClick(Preference p) {
        doStuff(p.getKey(), "Null");
        return true;
    }

    @SuppressWarnings("deprecation")
    private void disablePreference(String preferenceName) {
        PreferenceCategory category = (PreferenceCategory) getPreferenceScreen().findPreference("available_actions");
        Preference preference = getPreferenceScreen().findPreference(preferenceName);
        if (category != null && preference != null) {
            category.removePreference(preference);
        }
    }
}
