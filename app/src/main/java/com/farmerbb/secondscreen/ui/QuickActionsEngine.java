/* Copyright 2015 Braden Farmer
 * Copyright 2026 kabukabu (fork refactor)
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

package com.farmerbb.secondscreen.ui;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;

import com.farmerbb.secondscreen.R;
import com.farmerbb.secondscreen.service.LockDeviceService;
import com.farmerbb.secondscreen.util.U;

// Shared Quick Actions execution engine used by both the modern in-app sheet
// (ModernQuickActionsDialog) and TaskerQuickActionsActivity (for Tasker / shortcuts).
public final class QuickActionsEngine {

    private QuickActionsEngine() {}

    public static void loadCurrentProfile(Context context, SharedPreferences prefSaved, SharedPreferences prefCurrent) {
        SharedPreferences.Editor editor = prefSaved.edit();
        if (prefCurrent.getBoolean("not_active", true)) {
            editor.clear();
            editor.apply();
        } else if (!"quick_actions".equals(prefCurrent.getString("filename", "0"))) {
            SharedPreferences prefActive = context.getSharedPreferences(
                    prefCurrent.getString("filename", "0"), Context.MODE_PRIVATE);

            editor.putString("original_filename", prefCurrent.getString("filename", "0"));

            if ("fallback".equals(prefActive.getString("rotation_lock_new", "fallback"))
                    && prefActive.getBoolean("rotation_lock", false))
                editor.putString("rotation_lock_new", "landscape");
            else
                editor.putString("rotation_lock_new", prefActive.getString("rotation_lock_new", "do-nothing"));

            if ("fallback".equals(prefActive.getString("immersive_new", "fallback"))
                    && prefActive.getBoolean("immersive", false))
                editor.putString("immersive_new", "immersive-mode");
            else
                editor.putString("immersive_new", prefActive.getString("immersive_new", "do-nothing"));

            if (prefActive.getBoolean("overscan", false)) {
                editor.putBoolean("overscan", true);
                editor.putInt("overscan_left", prefActive.getInt("overscan_left", 20));
                editor.putInt("overscan_right", prefActive.getInt("overscan_right", 20));
                editor.putInt("overscan_top", prefActive.getInt("overscan_top", 20));
                editor.putInt("overscan_bottom", prefActive.getInt("overscan_bottom", 20));
            } else {
                editor.putBoolean("overscan", false);
                editor.putInt("overscan_left", 20);
                editor.putInt("overscan_right", 20);
                editor.putInt("overscan_top", 20);
                editor.putInt("overscan_bottom", 20);
            }

            editor.putString("profile_name", prefActive.getString(
                    "profile_name", context.getResources().getString(R.string.action_new)));
            editor.putBoolean("bluetooth_on", prefActive.getBoolean("bluetooth_on", false));
            editor.putBoolean("wifi_on", prefActive.getBoolean("wifi_on", false));
            editor.putBoolean("daydreams_on", prefActive.getBoolean("daydreams_on", false));
            editor.putBoolean("show_touches", prefActive.getBoolean("show_touches", false));
            editor.putBoolean("backlight_off", prefActive.getBoolean("backlight_off", false));
            editor.putBoolean("vibration_off", prefActive.getBoolean("vibration_off", false));
            editor.putString("size", prefActive.getString("size", "reset"));
            editor.putString("density", prefActive.getString("density", "reset"));
            editor.putBoolean("chrome", prefActive.getBoolean("chrome", false));
            editor.putString("ui_refresh", prefActive.getString("ui_refresh", "do-nothing"));
            editor.putBoolean("navbar", prefActive.getBoolean("navbar", false));
            editor.putString("screen_timeout", prefActive.getString("screen_timeout", "do-nothing"));
            editor.putBoolean("freeform", prefActive.getBoolean("freeform", false));
            editor.putString("hdmi_rotation", prefActive.getString("hdmi_rotation", "landscape"));
            editor.apply();
        }
    }

    public static void runQuickAction(Activity activity, String key, String value, boolean loadFromCurrent) {
        SharedPreferences prefSaved = U.getPrefQuickActions(activity);
        SharedPreferences prefCurrent = U.getPrefCurrent(activity);
        SharedPreferences prefMain = U.getPrefMain(activity);

        SharedPreferences.Editor editor = prefSaved.edit();
        SharedPreferences.Editor editorCurrent = prefCurrent.edit();

        if (loadFromCurrent)
            loadCurrentProfile(activity, prefSaved, prefCurrent);

        boolean blacklisted = false;
        boolean reset = false;

        if ("Toggle".equals(value)) {
            if (key.replace("temp_", "").equals(prefCurrent.getString("toggle", "null")))
                reset = true;
            else if ("null".equals(prefCurrent.getString("toggle", "null"))) {
                if (prefCurrent.getBoolean("not_active", true)
                        || !"quick_actions".equals(prefCurrent.getString("filename", "0")))
                    editorCurrent.putString("toggle", key.replace("temp_", ""));
            } else
                editorCurrent.remove("toggle");

            if (!reset)
                editorCurrent.putString("toggle", key.replace("temp_", ""));

            editorCurrent.apply();
        } else {
            if (!"null".equals(prefSaved.getString("toggle", "null")))
                editor.remove("toggle");

            switch (key) {
                case "temp_overscan":
                    switch (value) {
                        case "Off":
                            editor.putBoolean("overscan", false);
                            break;
                        case "20%":
                            applyOverscanPercent(editor, 10);
                            break;
                        case "40%":
                            applyOverscanPercent(editor, 20);
                            break;
                        case "60%":
                            applyOverscanPercent(editor, 30);
                            break;
                        case "80%":
                            applyOverscanPercent(editor, 40);
                            break;
                        case "100%":
                            applyOverscanPercent(editor, 50);
                            break;
                    }
                    break;
                case "temp_chrome":
                    if ("On".equals(value)) editor.putBoolean("chrome", true);
                    else if ("Off".equals(value)) editor.putBoolean("chrome", false);
                    break;
                case "temp_immersive":
                    if ("On".equals(value)) editor.putString("immersive_new", "immersive-mode");
                    else if ("Off".equals(value)) editor.putString("immersive_new", "do-nothing");
                    break;
                case "temp_immersive_new":
                    editor.putString("immersive_new", value);
                    break;
                case "temp_backlight_off":
                    if ("Off".equals(value)) editor.putBoolean("backlight_off", true);
                    else if ("On".equals(value)) editor.putBoolean("backlight_off", false);
                    break;
                case "temp_vibration_off":
                    if ("Off".equals(value)) editor.putBoolean("vibration_off", true);
                    else if ("On".equals(value)) editor.putBoolean("vibration_off", false);
                    break;
                case "temp_size":
                case "temp_density":
                    DisplayMetrics metrics = new DisplayMetrics();
                    WindowManager wm = (WindowManager) activity.getSystemService(Context.WINDOW_SERVICE);
                    if (wm != null) {
                        Display disp = wm.getDefaultDisplay();
                        if (disp != null) disp.getRealMetrics(metrics);
                    }

                    String requestedRes = " ";
                    String requestedDpi = " ";
                    if ("temp_size".equals(key)) {
                        requestedRes = value;
                        requestedDpi = prefSaved.getString("density", "reset");
                    } else {
                        requestedRes = prefSaved.getString("size", "reset");
                        requestedDpi = value;
                    }

                    blacklisted = U.isBlacklisted(activity, requestedRes, requestedDpi);
                    if (blacklisted && !prefMain.getBoolean("expert_mode", false)) {
                        U.showToastLong(activity, R.string.blacklisted);
                    } else {
                        editor.putString("temp_size".equals(key) ? "size" : "density", value);
                        if ("0".equals(prefSaved.getString("original_filename", "0"))) {
                            editor.putString("ui_refresh",
                                    Build.VERSION.SDK_INT < Build.VERSION_CODES.N ? "system-ui" : "do-nothing");
                            editorCurrent.putBoolean("force_safe_mode", true);
                            editorCurrent.apply();
                        }
                    }
                    break;
                case "temp_rotation_lock_new":
                    editor.putString("rotation_lock_new", value);
                    break;
                case "temp_freeform":
                    if ("On".equals(value)) editor.putBoolean("freeform", true);
                    else if ("Off".equals(value)) editor.putBoolean("freeform", false);
                    break;
                case "temp_hdmi_rotation":
                    editor.putString("hdmi_rotation", value);
                    break;
                case "temp_screen_timeout":
                    editor.putString("screen_timeout", value);
                    break;
            }
        }

        if (!reset) {
            if (!prefSaved.getBoolean("quick_actions_active", false))
                editor.putBoolean("quick_actions_active", true);

            if ("0".equals(prefSaved.getString("original_filename", "0")))
                editor.putString("profile_name",
                        activity.getResources().getString(R.string.bullet)
                                + " " + U.generateBlurb(activity, key, value, true)
                                + " " + activity.getResources().getString(R.string.bullet));
        }

        editor.apply();

        if (reset) {
            runResetSettings(activity);
        } else if (prefMain.getBoolean("first-run", false)
                && !(blacklisted && !prefMain.getBoolean("expert_mode", false))) {
            U.loadProfile(activity, "quick_actions");
        }
    }

    private static void applyOverscanPercent(SharedPreferences.Editor editor, int pct) {
        editor.putBoolean("overscan", true);
        editor.putInt("overscan_left", pct);
        editor.putInt("overscan_right", pct);
        editor.putInt("overscan_top", pct);
        editor.putInt("overscan_bottom", pct);
    }

    public static void runResetSettings(Context context) {
        SharedPreferences prefCurrent = U.getPrefCurrent(context);
        SharedPreferences prefSaved = U.getPrefQuickActions(context);
        String original = prefSaved.getString("original_filename", "quick_actions");

        prefSaved.edit().clear().apply();

        if ("quick_actions".equals(original)) {
            if (!prefCurrent.getBoolean("not_active", true))
                U.turnOffProfile(context);
        } else {
            U.loadProfile(context, original);
        }
    }

    public static void lockDevice(Context context) {
        Intent intent = new Intent(context, LockDeviceService.class);
        U.startService(context, intent);
    }
}
