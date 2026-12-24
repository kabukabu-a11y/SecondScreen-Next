/* Copyright 2015 Braden Farmer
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

package com.farmerbb.secondscreen.fragment;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.preference.CheckBoxPreference;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.Preference.OnPreferenceClickListener;
import android.preference.PreferenceFragment;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import android.view.MenuItem;
import android.view.View;
import android.widget.ListView;

import com.farmerbb.secondscreen.R;
import com.farmerbb.secondscreen.activity.HdmiProfileSelectActivity;
import com.farmerbb.secondscreen.activity.NotificationSettingsActivity;
import com.farmerbb.secondscreen.service.DisplayConnectionService;
import com.farmerbb.secondscreen.service.SafeModeToggleService;
import com.farmerbb.secondscreen.util.ForkFeatures;
import com.farmerbb.secondscreen.util.U;

import java.util.List;

import android.view.inputmethod.InputMethodInfo;

import rikka.shizuku.Shizuku;

import java.io.File;
import java.io.IOException;

// Fragment launched as part of FragmentContainerActivity that shows a list of application settings.
// Settings are saved as soon as onPause is called or the back button is pressed.
// The DisplayConnectionService is also started or stopped at that time, based on if the "Enable
// auto-start" preference is checked.
public final class SettingsFragment extends PreferenceFragment implements OnPreferenceClickListener, Shizuku.OnRequestPermissionResultListener {

    boolean addPrefs = true;
    boolean safeMode = false;
    boolean saveSettings;

    /* The activity that creates an instance of this fragment must
     * implement this interface in order to receive event call backs. */
    public interface Listener {
        void showExpertModeDialog(CheckBoxPreference checkBoxPreference);
        void showSafeModeDialog(CheckBoxPreference checkBoxPreference);
    }

    // Use this instance of the interface to deliver action events
    Listener listener;

    // Override the Fragment.onAttach() method to instantiate the Listener
    @SuppressWarnings("deprecation")
    @Override
    public void onAttach(Activity activity) {
        super.onAttach(activity);
        // Verify that the host activity implements the callback interface
        try {
            // Instantiate the Listener so we can send events to the host
            listener = (Listener) activity;
        } catch (ClassCastException e) {
            // The activity doesn't implement the interface, throw exception
            throw new ClassCastException(activity
                    + " must implement Listener");
        }
    }

    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        super.onActivityCreated(savedInstanceState);

        // Set values
        setRetainInstance(true);
        setHasOptionsMenu(true);

        if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            // Change window title
            getActivity().setTitle(getResources().getString(R.string.action_settings));

            // Remove dividers
            View rootView = getView();
            if(rootView != null) {
                ListView list = rootView.findViewById(android.R.id.list);
                if(list != null) list.setDivider(null);
            }
        } else
            getActivity().setTitle(" " + getResources().getString(R.string.action_settings));

        // Show the Up button in the action bar.
        ((AppCompatActivity) getActivity()).getSupportActionBar().setDisplayHomeAsUpEnabled(true);
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onStart() {
        super.onStart();

        SharedPreferences prefMain = U.getPrefMain(getActivity());
        SharedPreferences prefNew = U.getPrefNew(getActivity());
        SharedPreferences.Editor editor = prefNew.edit();

        editor.putBoolean("safe_mode", prefMain.getBoolean("safe_mode", false));
        editor.putBoolean("hdmi", prefMain.getBoolean("hdmi", true));
        editor.putBoolean("expert_mode", prefMain.getBoolean("expert_mode", false));
        editor.putBoolean("force_backlight_off", prefMain.getBoolean("force_backlight_off", false));
        editor.putBoolean("tasker_enabled", prefMain.getBoolean("tasker_enabled", true));
        // Fork settings
        editor.putString(ForkFeatures.KEY_THEME_MODE, prefMain.getString(ForkFeatures.KEY_THEME_MODE, "system"));
        editor.putBoolean(ForkFeatures.KEY_FULL_AUTO, prefMain.getBoolean(ForkFeatures.KEY_FULL_AUTO, false));
        editor.putBoolean(ForkFeatures.KEY_IME_SWITCH, prefMain.getBoolean(ForkFeatures.KEY_IME_SWITCH, false));
        editor.putBoolean(ForkFeatures.KEY_LAUNCHER_SWITCH, prefMain.getBoolean(ForkFeatures.KEY_LAUNCHER_SWITCH, false));
        editor.putBoolean(ForkFeatures.KEY_BLACK_AUTO, prefMain.getBoolean(ForkFeatures.KEY_BLACK_AUTO, false));
        editor.putString(ForkFeatures.KEY_BLACK_MODE, prefMain.getString(ForkFeatures.KEY_BLACK_MODE, "clock"));
        editor.putString(ForkFeatures.KEY_AUDIO_OUTPUT, prefMain.getString(ForkFeatures.KEY_AUDIO_OUTPUT, "auto"));
        editor.putString(ForkFeatures.KEY_DISPLAY_TARGET, prefMain.getString(ForkFeatures.KEY_DISPLAY_TARGET, "auto"));
        editor.putString(ForkFeatures.KEY_OVERSCAN_EXPAND, prefMain.getString(ForkFeatures.KEY_OVERSCAN_EXPAND, "0"));
        String imeTarget = prefMain.getString(ForkFeatures.KEY_IME_TARGET, null);
        if(imeTarget != null) editor.putString(ForkFeatures.KEY_IME_TARGET, imeTarget);
        String launcherTarget = prefMain.getString(ForkFeatures.KEY_LAUNCHER_TARGET, null);
        if(launcherTarget != null) editor.putString(ForkFeatures.KEY_LAUNCHER_TARGET, launcherTarget);
        editor.putBoolean(ForkFeatures.KEY_TOUCH_GUARD, prefMain.getBoolean(ForkFeatures.KEY_TOUCH_GUARD, false));
        editor.putString(ForkFeatures.KEY_BLACK_FAILSAFE_HOURS, prefMain.getString(ForkFeatures.KEY_BLACK_FAILSAFE_HOURS, "0"));
        editor.putBoolean(ForkFeatures.KEY_INPUT_OPT, prefMain.getBoolean(ForkFeatures.KEY_INPUT_OPT, false));
        editor.putString(ForkFeatures.KEY_POINTER_SPEED, prefMain.getString(ForkFeatures.KEY_POINTER_SPEED, "0"));
        editor.putBoolean(ForkFeatures.KEY_CHARGE_LIMIT, prefMain.getBoolean(ForkFeatures.KEY_CHARGE_LIMIT, false));
        editor.putString(ForkFeatures.KEY_AUTOLAUNCH_PKG, prefMain.getString(ForkFeatures.KEY_AUTOLAUNCH_PKG, ""));
        // kabu.16
        editor.putString(ForkFeatures.KEY_INPUT_TARGET, prefMain.getString(ForkFeatures.KEY_INPUT_TARGET, "auto"));
        editor.putBoolean(ForkFeatures.KEY_TV_SWITCH, prefMain.getBoolean(ForkFeatures.KEY_TV_SWITCH, false));
        editor.putString(ForkFeatures.KEY_TV_APPS, prefMain.getString(ForkFeatures.KEY_TV_APPS, ""));
        editor.putBoolean(ForkFeatures.KEY_USB_DONGLE, prefMain.getBoolean(ForkFeatures.KEY_USB_DONGLE, true));
        editor.putBoolean(ForkFeatures.KEY_USB_DONGLE_AUTO_OFF, prefMain.getBoolean(ForkFeatures.KEY_USB_DONGLE_AUTO_OFF, false));
        editor.putString(ForkFeatures.KEY_USB_DONGLE_VID_PID, ForkFeatures.getUsbDongleVidPid(prefMain));
        editor.apply();

        if(addPrefs) {
            // Add preferences
            addPreferencesFromResource(R.xml.settings_preferences);

            // Set OnClickListeners for certain preferences
            findPreference("safe_mode").setOnPreferenceClickListener(this);
            findPreference("expert_mode").setOnPreferenceClickListener(this);
            findPreference("hdmi_select_profile").setOnPreferenceClickListener(this);
            findPreference("notification_settings").setOnPreferenceClickListener(this);
            findPreference("fork_ime_select").setOnPreferenceClickListener(this);
            findPreference("fork_launcher_select").setOnPreferenceClickListener(this);
            findPreference("fork_ime_switch").setOnPreferenceClickListener(this);
            findPreference("fork_launcher_switch").setOnPreferenceClickListener(this);
            findPreference("fork_display_profile_assign").setOnPreferenceClickListener(this);
            findPreference("fork_autolaunch_select").setOnPreferenceClickListener(this);
            findPreference("fork_tv_apps_select").setOnPreferenceClickListener(this);
            findPreference("fork_usb_dongle").setOnPreferenceClickListener(this);
            findPreference("fork_usb_dongle_auto_off").setOnPreferenceClickListener(this);
            findPreference("fork_usb_dongle_vid_pid").setOnPreferenceClickListener(this);
            Preference exactAlarm = findPreference("fork_exact_alarm");
            if(exactAlarm != null)
                exactAlarm.setOnPreferenceClickListener(this);
            ((ListPreference) findPreference("fork_audio_output"))
                    .setOnPreferenceChangeListener((preference, newValue) -> {
                        U.getPrefMain(getActivity()).edit()
                                .putString(ForkFeatures.KEY_AUDIO_OUTPUT, (String) newValue).apply();
                        ForkFeatures.applyAudioOutput(getActivity());
                        return true;
                    });
            ((ListPreference) findPreference("fork_theme_mode"))
                    .setOnPreferenceChangeListener((preference, newValue) -> {
                        String mode = (String) newValue;
                        if("light".equals(mode))
                            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
                        else if("dark".equals(mode))
                            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
                        else
                            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
                        return true;
                    });

            addPrefs = false;
        }

        saveSettings = true;
    }

    @Override
    public void onStop() {
        super.onStop();

        if(saveSettings)
            saveSettings();
    }

    @Override
    public void onResume() {
        super.onResume();

        SharedPreferences prefMain = U.getPrefMain(getActivity());
        if(prefMain.getString("hdmi_load_profile", "show_list").equals("show_list"))
            findPreference("hdmi_select_profile").setSummary(getResources().getString(R.string.show_list));
        else {
            File file = new File(getActivity().getFilesDir() + File.separator + prefMain.getString("hdmi_load_profile", "show_list"));
            if(file.exists()) {
                try {
                    findPreference("hdmi_select_profile").setSummary(getResources().getString(R.string.action_load, U.getProfileTitle(getActivity(), prefMain.getString("hdmi_load_profile", "show_list"))));
                } catch (IOException e) { /* Gracefully fail */ }
            } else
                findPreference("hdmi_select_profile").setSummary(getResources().getString(R.string.show_list));
        }

        updateForkSummaries();
    }

    private void updateForkSummaries() {
        SharedPreferences prefNew = U.getPrefNew(getActivity());
        PackageManager pm = getActivity().getPackageManager();

        String imeTarget = prefNew.getString(ForkFeatures.KEY_IME_TARGET, null);
        String imeSummary = getString(R.string.fork_not_selected);
        if(imeTarget != null) {
            for(InputMethodInfo info : ForkFeatures.listInputMethods(getActivity())) {
                if(info.getId().equals(imeTarget)) {
                    imeSummary = info.loadLabel(pm).toString();
                    break;
                }
            }
        }
        findPreference("fork_ime_select").setSummary(imeSummary);

        String launcherTarget = prefNew.getString(ForkFeatures.KEY_LAUNCHER_TARGET, null);
        String launcherSummary = getString(R.string.fork_not_selected);
        if(launcherTarget != null) {
            ComponentName component = ComponentName.unflattenFromString(launcherTarget);
            if(component != null) {
                try {
                    launcherSummary = pm.getActivityInfo(component, 0).loadLabel(pm).toString();
                } catch (PackageManager.NameNotFoundException e) {
                    launcherSummary = component.getPackageName();
                }
            }
        }
        findPreference("fork_launcher_select").setSummary(launcherSummary);

        String autolaunchPkg = prefNew.getString(ForkFeatures.KEY_AUTOLAUNCH_PKG, "");
        String autolaunchSummary = getString(R.string.fork_none);
        if(autolaunchPkg != null && !autolaunchPkg.isEmpty()) {
            try {
                autolaunchSummary = pm.getApplicationLabel(
                        pm.getApplicationInfo(autolaunchPkg, 0)).toString();
            } catch (PackageManager.NameNotFoundException e) {
                autolaunchSummary = autolaunchPkg;
            }
        }
        findPreference("fork_autolaunch_select").setSummary(autolaunchSummary);

        SharedPreferences prefMain = U.getPrefMain(getActivity());
        String lastDisplay = prefMain.getString(ForkFeatures.KEY_LAST_DISPLAY_NAME, null);
        if(lastDisplay != null)
            findPreference("fork_display_profile_assign").setSummary(lastDisplay);

        // kabu.16: TV-UI apps
        java.util.List<String> tvApps = ForkFeatures.getTvApps(prefNew);
        String tvSummary;
        if(tvApps.isEmpty())
            tvSummary = getString(R.string.fork_not_selected);
        else {
            StringBuilder sb = new StringBuilder();
            for(String pkg : tvApps) {
                if(sb.length() > 0) sb.append(", ");
                try {
                    sb.append(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
                } catch (PackageManager.NameNotFoundException e) {
                    sb.append(pkg);
                }
            }
            tvSummary = sb.toString();
        }
        tvSummary += "\n" + getString(ForkFeatures.tvModuleInstalled(getActivity())
                ? R.string.fork_tv_module_found : R.string.fork_tv_module_missing);
        findPreference("fork_tv_apps_select").setSummary(tvSummary);

        Preference usbDongle = findPreference("fork_usb_dongle");
        if(usbDongle != null) {
            if(ForkFeatures.usbDongleEnabled(getActivity())
                    && !prefMain.getBoolean(ForkFeatures.KEY_USB_DONGLE_ROOT_OK, true))
                usbDongle.setSummary(R.string.fork_usb_dongle_no_root_summary);
            else
                usbDongle.setSummary(R.string.fork_usb_dongle_summary);
        }
        Preference usbDongleId = findPreference("fork_usb_dongle_vid_pid");
        if(usbDongleId != null)
            usbDongleId.setSummary(ForkFeatures.getUsbDongleVidPid(prefMain));
        Preference exactAlarm = findPreference("fork_exact_alarm");
        if(exactAlarm != null) {
            if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                android.app.AlarmManager am = (android.app.AlarmManager)
                        getActivity().getSystemService(Context.ALARM_SERVICE);
                boolean granted = am != null && am.canScheduleExactAlarms();
                exactAlarm.setEnabled(true);
                exactAlarm.setSummary(granted
                        ? R.string.fork_exact_alarm_granted
                        : R.string.fork_exact_alarm_denied);
            } else {
                exactAlarm.setEnabled(false);
                exactAlarm.setSummary(R.string.fork_exact_alarm_not_needed);
            }
        }
        Preference blackAuto = findPreference("fork_black_auto");
        if(!ForkFeatures.blackModeSupported()) {
            blackAuto.setEnabled(false);
            blackAuto.setSummary(R.string.fork_black_unsupported);
        }
    }

    private void showImeSelectDialog() {
        final List<InputMethodInfo> list = ForkFeatures.listInputMethods(getActivity());
        PackageManager pm = getActivity().getPackageManager();
        CharSequence[] labels = new CharSequence[list.size()];
        for(int i = 0; i < list.size(); i++)
            labels[i] = list.get(i).loadLabel(pm);
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.fork_ime_select_title)
                .setItems(labels, (dialog, which) -> {
                    U.getPrefNew(getActivity()).edit()
                            .putString(ForkFeatures.KEY_IME_TARGET, list.get(which).getId())
                            .apply();
                    updateForkSummaries();
                })
                .show();
    }

    private void showLauncherSelectDialog() {
        final List<ResolveInfo> list = ForkFeatures.listLaunchers(getActivity());
        PackageManager pm = getActivity().getPackageManager();
        CharSequence[] labels = new CharSequence[list.size()];
        for(int i = 0; i < list.size(); i++)
            labels[i] = list.get(i).loadLabel(pm);
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.fork_launcher_select_title)
                .setItems(labels, (dialog, which) -> {
                    ResolveInfo info = list.get(which);
                    String component = new ComponentName(
                            info.activityInfo.packageName, info.activityInfo.name).flattenToString();
                    U.getPrefNew(getActivity()).edit()
                            .putString(ForkFeatures.KEY_LAUNCHER_TARGET, component)
                            .apply();
                    updateForkSummaries();
                })
                .show();
    }

    private void showDisplayProfileDialog() {
        SharedPreferences prefMain = U.getPrefMain(getActivity());
        String displayKey = prefMain.getString(ForkFeatures.KEY_LAST_DISPLAY_KEY, null);
        if(displayKey == null) {
            U.showToast(getActivity(), R.string.fork_display_profile_none);
            return;
        }
        String[][] profiles = U.listProfiles(getActivity());
        if(profiles == null || profiles[0].length == 0) {
            U.showToast(getActivity(), R.string.no_profiles_found);
            return;
        }
        CharSequence[] labels = new CharSequence[profiles[1].length + 1];
        labels[0] = getString(R.string.fork_none);
        System.arraycopy(profiles[1], 0, labels, 1, profiles[1].length);
        new AlertDialog.Builder(getActivity())
                .setTitle(prefMain.getString(ForkFeatures.KEY_LAST_DISPLAY_NAME, displayKey))
                .setItems(labels, (dialog, which) -> {
                    SharedPreferences.Editor editor = U.getPrefMain(getActivity()).edit();
                    if(which == 0)
                        editor.remove(ForkFeatures.KEY_DISPLAY_PROFILE_PREFIX + displayKey);
                    else
                        editor.putString(ForkFeatures.KEY_DISPLAY_PROFILE_PREFIX + displayKey,
                                profiles[0][which - 1]);
                    editor.apply();
                })
                .show();
    }

    private void showAutolaunchSelectDialog() {
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        final List<ResolveInfo> list = getActivity().getPackageManager()
                .queryIntentActivities(intent, 0);
        java.util.Collections.sort(list, (a, b) -> a.loadLabel(getActivity().getPackageManager())
                .toString().compareToIgnoreCase(
                        b.loadLabel(getActivity().getPackageManager()).toString()));
        PackageManager pm = getActivity().getPackageManager();
        CharSequence[] labels = new CharSequence[list.size() + 1];
        labels[0] = getString(R.string.fork_none);
        for(int i = 0; i < list.size(); i++)
            labels[i + 1] = list.get(i).loadLabel(pm);
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.fork_autolaunch_title)
                .setItems(labels, (dialog, which) -> {
                    U.getPrefNew(getActivity()).edit()
                            .putString(ForkFeatures.KEY_AUTOLAUNCH_PKG,
                                    which == 0 ? "" : list.get(which - 1).activityInfo.packageName)
                            .apply();
                    updateForkSummaries();
                })
                .show();
    }

    // kabu.16: multi-select of launchable apps for TV UI switching.
    private void showTvAppsSelectDialog() {
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        final PackageManager pm = getActivity().getPackageManager();
        List<ResolveInfo> resolved = pm.queryIntentActivities(intent, 0);
        final java.util.List<String> pkgs = new java.util.ArrayList<>();
        final java.util.List<CharSequence> labelList = new java.util.ArrayList<>();
        java.util.Collections.sort(resolved, (a, b) -> a.loadLabel(pm).toString()
                .compareToIgnoreCase(b.loadLabel(pm).toString()));
        String self = getActivity().getPackageName();
        for(ResolveInfo info : resolved) {
            String pkg = info.activityInfo.packageName;
            if(pkg.equals(self) || pkgs.contains(pkg)) continue;
            pkgs.add(pkg);
            labelList.add(info.loadLabel(pm));
        }
        final java.util.List<String> selected = ForkFeatures.getTvApps(U.getPrefNew(getActivity()));
        // Keep selections whose app is no longer listed (e.g. uninstalled).
        final java.util.List<String> keep = new java.util.ArrayList<>();
        for(String pkg : selected)
            if(!pkgs.contains(pkg)) keep.add(pkg);
        CharSequence[] labels = labelList.toArray(new CharSequence[0]);
        final boolean[] checked = new boolean[pkgs.size()];
        for(int i = 0; i < pkgs.size(); i++)
            checked[i] = selected.contains(pkgs.get(i));
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.fork_tv_apps_title)
                .setMultiChoiceItems(labels, checked, (dialog, which, isChecked) -> checked[which] = isChecked)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    StringBuilder sb = new StringBuilder();
                    for(String pkg : keep) {
                        if(sb.length() > 0) sb.append(',');
                        sb.append(pkg);
                    }
                    for(int i = 0; i < pkgs.size(); i++) {
                        if(!checked[i]) continue;
                        if(sb.length() > 0) sb.append(',');
                        sb.append(pkgs.get(i));
                    }
                    U.getPrefNew(getActivity()).edit()
                            .putString(ForkFeatures.KEY_TV_APPS, sb.toString())
                            .apply();
                    updateForkSummaries();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void requestShizukuIfNeeded() {
        if(ForkFeatures.shizukuAvailable() && !ForkFeatures.shizukuGranted()) {
            try {
                Shizuku.addRequestPermissionResultListener(this);
                Shizuku.requestPermission(1001);
            } catch (Throwable t) { /* Gracefully fail */ }
        }
    }

    @Override
    public void onRequestPermissionResult(int requestCode, int grantResult) {
        try {
            Shizuku.removeRequestPermissionResultListener(this);
        } catch (Throwable t) { /* Gracefully fail */ }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {// Override default Android "up" behavior to instead mimic the back button
            this.onBackPressed();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    public void onBackPressed() {
        saveSettings();
        getActivity().finish();
    }

    private void saveSettings() {
        saveSettings = false;

        SharedPreferences prefNew = U.getPrefNew(getActivity());
        SharedPreferences prefMain = U.getPrefMain(getActivity());

        // Handle turning on/off safe mode
        if(safeMode) {
            safeMode = false;

            Intent serviceIntent = new Intent(getActivity(), SafeModeToggleService.class);
            if(prefNew.getBoolean("safe_mode", false) && !prefMain.getBoolean("safe_mode", false)) {
                serviceIntent.putExtra("safe_mode", true);
                U.startService(getActivity(), serviceIntent);
            } else if(!prefNew.getBoolean("safe_mode", false) && prefMain.getBoolean("safe_mode", false)) {
                serviceIntent.putExtra("safe_mode", false);
                U.startService(getActivity(), serviceIntent);
            }
        }

        // Handle starting/stopping DisplayConnectionService
        Intent serviceIntent = new Intent(getActivity(), DisplayConnectionService.class);
        if(prefNew.getBoolean("hdmi", true))
            U.startService(getActivity(), serviceIntent);
        else
            getActivity().stopService(serviceIntent);

        // Save settings
        SharedPreferences.Editor editor = prefMain.edit();
        editor.putBoolean("safe_mode", prefNew.getBoolean("safe_mode", false));
        editor.putBoolean("hdmi", prefNew.getBoolean("hdmi", true));
        editor.putBoolean("expert_mode", prefNew.getBoolean("expert_mode", false));
        editor.putBoolean("force_backlight_off", prefNew.getBoolean("force_backlight_off", false));
        editor.putBoolean("tasker_enabled", prefNew.getBoolean("tasker_enabled", true));
        // Fork settings
        editor.putString(ForkFeatures.KEY_THEME_MODE, prefNew.getString(ForkFeatures.KEY_THEME_MODE, "system"));
        editor.putBoolean(ForkFeatures.KEY_FULL_AUTO, prefNew.getBoolean(ForkFeatures.KEY_FULL_AUTO, false));
        editor.putBoolean(ForkFeatures.KEY_IME_SWITCH, prefNew.getBoolean(ForkFeatures.KEY_IME_SWITCH, false));
        editor.putBoolean(ForkFeatures.KEY_LAUNCHER_SWITCH, prefNew.getBoolean(ForkFeatures.KEY_LAUNCHER_SWITCH, false));
        editor.putBoolean(ForkFeatures.KEY_BLACK_AUTO, prefNew.getBoolean(ForkFeatures.KEY_BLACK_AUTO, false));
        editor.putString(ForkFeatures.KEY_BLACK_MODE, prefNew.getString(ForkFeatures.KEY_BLACK_MODE, "clock"));
        editor.putString(ForkFeatures.KEY_AUDIO_OUTPUT, prefNew.getString(ForkFeatures.KEY_AUDIO_OUTPUT, "auto"));
        editor.putString(ForkFeatures.KEY_DISPLAY_TARGET, prefNew.getString(ForkFeatures.KEY_DISPLAY_TARGET, "auto"));
        editor.putString(ForkFeatures.KEY_OVERSCAN_EXPAND, prefNew.getString(ForkFeatures.KEY_OVERSCAN_EXPAND, "0"));
        String imeTarget = prefNew.getString(ForkFeatures.KEY_IME_TARGET, null);
        if(imeTarget != null) editor.putString(ForkFeatures.KEY_IME_TARGET, imeTarget);
        String launcherTarget = prefNew.getString(ForkFeatures.KEY_LAUNCHER_TARGET, null);
        if(launcherTarget != null) editor.putString(ForkFeatures.KEY_LAUNCHER_TARGET, launcherTarget);
        editor.putBoolean(ForkFeatures.KEY_TOUCH_GUARD, prefNew.getBoolean(ForkFeatures.KEY_TOUCH_GUARD, false));
        editor.putString(ForkFeatures.KEY_BLACK_FAILSAFE_HOURS, prefNew.getString(ForkFeatures.KEY_BLACK_FAILSAFE_HOURS, "0"));
        editor.putBoolean(ForkFeatures.KEY_INPUT_OPT, prefNew.getBoolean(ForkFeatures.KEY_INPUT_OPT, false));
        editor.putString(ForkFeatures.KEY_POINTER_SPEED, prefNew.getString(ForkFeatures.KEY_POINTER_SPEED, "0"));
        editor.putBoolean(ForkFeatures.KEY_CHARGE_LIMIT, prefNew.getBoolean(ForkFeatures.KEY_CHARGE_LIMIT, false));
        editor.putString(ForkFeatures.KEY_AUTOLAUNCH_PKG, prefNew.getString(ForkFeatures.KEY_AUTOLAUNCH_PKG, ""));
        // kabu.16: new settings must be copied here too, or they are lost
        editor.putString(ForkFeatures.KEY_INPUT_TARGET, prefNew.getString(ForkFeatures.KEY_INPUT_TARGET, "auto"));
        editor.putBoolean(ForkFeatures.KEY_TV_SWITCH, prefNew.getBoolean(ForkFeatures.KEY_TV_SWITCH, false));
        editor.putString(ForkFeatures.KEY_TV_APPS, prefNew.getString(ForkFeatures.KEY_TV_APPS, ""));
        editor.putBoolean(ForkFeatures.KEY_USB_DONGLE, prefNew.getBoolean(ForkFeatures.KEY_USB_DONGLE, true));
        editor.putBoolean(ForkFeatures.KEY_USB_DONGLE_AUTO_OFF, prefNew.getBoolean(ForkFeatures.KEY_USB_DONGLE_AUTO_OFF, false));
        editor.putString(ForkFeatures.KEY_USB_DONGLE_VID_PID, ForkFeatures.getUsbDongleVidPid(prefNew));
        editor.apply();

        // Cleanup
        SharedPreferences.Editor prefNewEditor = prefNew.edit();
        prefNewEditor.remove("safe_mode");
        prefNewEditor.remove("hdmi");
        prefNewEditor.remove("expert_mode");
        prefNewEditor.remove("force_backlight_off");
        prefNewEditor.remove("tasker_enabled");
        prefNewEditor.remove(ForkFeatures.KEY_THEME_MODE);
        prefNewEditor.remove(ForkFeatures.KEY_FULL_AUTO);
        prefNewEditor.remove(ForkFeatures.KEY_IME_SWITCH);
        prefNewEditor.remove(ForkFeatures.KEY_LAUNCHER_SWITCH);
        prefNewEditor.remove(ForkFeatures.KEY_BLACK_AUTO);
        prefNewEditor.remove(ForkFeatures.KEY_BLACK_MODE);
        prefNewEditor.remove(ForkFeatures.KEY_AUDIO_OUTPUT);
        prefNewEditor.remove(ForkFeatures.KEY_DISPLAY_TARGET);
        prefNewEditor.remove(ForkFeatures.KEY_OVERSCAN_EXPAND);
        prefNewEditor.remove(ForkFeatures.KEY_IME_TARGET);
        prefNewEditor.remove(ForkFeatures.KEY_LAUNCHER_TARGET);
        prefNewEditor.remove(ForkFeatures.KEY_TOUCH_GUARD);
        prefNewEditor.remove(ForkFeatures.KEY_BLACK_FAILSAFE_HOURS);
        prefNewEditor.remove(ForkFeatures.KEY_INPUT_OPT);
        prefNewEditor.remove(ForkFeatures.KEY_POINTER_SPEED);
        prefNewEditor.remove(ForkFeatures.KEY_CHARGE_LIMIT);
        prefNewEditor.remove(ForkFeatures.KEY_AUTOLAUNCH_PKG);
        prefNewEditor.remove(ForkFeatures.KEY_INPUT_TARGET);
        prefNewEditor.remove(ForkFeatures.KEY_TV_SWITCH);
        prefNewEditor.remove(ForkFeatures.KEY_TV_APPS);
        prefNewEditor.remove(ForkFeatures.KEY_USB_DONGLE);
        prefNewEditor.remove(ForkFeatures.KEY_USB_DONGLE_AUTO_OFF);
        prefNewEditor.remove(ForkFeatures.KEY_USB_DONGLE_VID_PID);
        prefNewEditor.apply();
    }

    @Override
    public boolean onPreferenceClick(Preference p) {
        SharedPreferences prefCurrent = U.getPrefCurrent(getActivity());
        SharedPreferences prefNew = U.getPrefNew(getActivity());

        switch(p.getKey()) {
            case "safe_mode":
                if(!prefNew.getBoolean("safe_mode", true)) {
                    SharedPreferences.Editor editor = prefNew.edit();
                    editor.putBoolean("safe_mode", true);
                    editor.apply();

                    CheckBoxPreference checkBoxPreference = (CheckBoxPreference) p;
                    checkBoxPreference.setChecked(true);

                    listener.showSafeModeDialog(checkBoxPreference);
                } else
                    safeModePrefChanged();
                break;
            case "hdmi_select_profile":
                // Get number of files
                int numOfFiles = U.getNumOfFiles(getActivity().getFilesDir());

                if(numOfFiles == 0)
                    U.showToast(getActivity(), R.string.no_profiles_found);
                else {
                    Intent intent = new Intent(getActivity(), HdmiProfileSelectActivity.class);
                    startActivity(intent);
                }
                break;
            case "expert_mode":
                if(prefNew.getBoolean("expert_mode", false)) {
                    SharedPreferences.Editor editor = prefNew.edit();
                    editor.putBoolean("expert_mode", false);
                    editor.apply();

                    CheckBoxPreference checkBoxPreference = (CheckBoxPreference) p;
                    checkBoxPreference.setChecked(false);

                    listener.showExpertModeDialog(checkBoxPreference);
                }
                break;
            case "fork_ime_select":
                showImeSelectDialog();
                break;
            case "fork_launcher_select":
                showLauncherSelectDialog();
                break;
            case "fork_display_profile_assign":
                showDisplayProfileDialog();
                break;
            case "fork_autolaunch_select":
                showAutolaunchSelectDialog();
                break;
            case "fork_tv_apps_select":
                showTvAppsSelectDialog();
                break;
            case "fork_usb_dongle":
                U.getPrefMain(getActivity()).edit()
                        .putBoolean(ForkFeatures.KEY_USB_DONGLE,
                                ((CheckBoxPreference) p).isChecked()).apply();
                ForkFeatures.syncUsbDongleAsync(getActivity(), true);
                break;
            case "fork_usb_dongle_auto_off":
                U.getPrefMain(getActivity()).edit()
                        .putBoolean(ForkFeatures.KEY_USB_DONGLE_AUTO_OFF,
                                ((CheckBoxPreference) p).isChecked()).apply();
                ForkFeatures.syncUsbDongleAsync(getActivity(), false);
                break;
            case "fork_usb_dongle_vid_pid":
                showUsbDongleVidPidDialog();
                break;
            case "fork_exact_alarm":
                if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    try {
                        Intent i = new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                android.net.Uri.parse("package:" + getActivity().getPackageName()));
                        startActivity(i);
                    } catch (Throwable ignored) {}
                }
                break;
            case "fork_ime_switch":
            case "fork_launcher_switch":
                if(((CheckBoxPreference) p).isChecked())
                    requestShizukuIfNeeded();
                break;
            case "notification_settings":
                Intent intent = new Intent(getActivity(), NotificationSettingsActivity.class);
                startActivity(intent);
                break;
        }

        return true;
    }


    private void showUsbDongleVidPidDialog() {
        final android.widget.EditText input = new android.widget.EditText(getActivity());
        input.setSingleLine(true);
        input.setHint(ForkFeatures.DEFAULT_USB_DONGLE_VID_PID);
        input.setText(ForkFeatures.getUsbDongleVidPid(U.getPrefMain(getActivity())));
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.fork_usb_dongle_id_title)
                .setMessage(R.string.fork_usb_dongle_id_hint)
                .setView(input)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    String raw = input.getText().toString().trim();
                    if (!ForkFeatures.isValidUsbDongleVidPid(raw)) {
                        U.showToast(getActivity(), R.string.fork_usb_dongle_id_invalid);
                        return;
                    }
                    String normalized = ForkFeatures.normalizeUsbDongleVidPid(raw);
                    U.getPrefMain(getActivity()).edit()
                            .putString(ForkFeatures.KEY_USB_DONGLE_VID_PID, normalized).apply();
                    U.getPrefNew(getActivity()).edit()
                            .putString(ForkFeatures.KEY_USB_DONGLE_VID_PID, normalized).apply();
                    updateForkSummaries();
                    ForkFeatures.syncUsbDongleAsync(getActivity(), true);
                })
                .setNeutralButton(R.string.fork_usb_dongle_id_reset, (dialog, which) -> {
                    U.getPrefMain(getActivity()).edit()
                            .putString(ForkFeatures.KEY_USB_DONGLE_VID_PID, ForkFeatures.DEFAULT_USB_DONGLE_VID_PID).apply();
                    U.getPrefNew(getActivity()).edit()
                            .putString(ForkFeatures.KEY_USB_DONGLE_VID_PID, ForkFeatures.DEFAULT_USB_DONGLE_VID_PID).apply();
                    updateForkSummaries();
                    ForkFeatures.syncUsbDongleAsync(getActivity(), true);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    public void onExpertModeDialogPositiveClick(CheckBoxPreference checkBoxPreference) {
        try {
            checkBoxPreference.setChecked(true);

            SharedPreferences prefNew = U.getPrefNew(getActivity());
            SharedPreferences.Editor editor = prefNew.edit();
            editor.putBoolean("expert_mode", true);
            editor.apply();
        } catch (NullPointerException e) { /* Gracefully fail */ }
    }

    public void onSafeModeDialogPositiveClick(CheckBoxPreference checkBoxPreference) {
        try {
            checkBoxPreference.setChecked(false);

            SharedPreferences prefNew = U.getPrefNew(getActivity());
            SharedPreferences.Editor editor = prefNew.edit();
            editor.putBoolean("safe_mode", false);
            editor.apply();

            safeModePrefChanged();
        } catch (NullPointerException e) { /* Gracefully fail */ }
    }

    private void safeModePrefChanged() {
        SharedPreferences prefCurrent = U.getPrefCurrent(getActivity());
        if(!prefCurrent.getBoolean("not_active", true) && !"quick_actions".equals(prefCurrent.getString("filename", "0")))
            safeMode = true;
    }
}
