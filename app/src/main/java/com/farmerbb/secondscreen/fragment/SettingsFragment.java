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
import android.app.AlarmManager;
import android.app.Dialog;
import android.app.Fragment;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.preference.CheckBoxPreference;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;
import androidx.transition.AutoTransition;
import androidx.transition.TransitionManager;

import com.farmerbb.secondscreen.R;
import com.farmerbb.secondscreen.activity.HdmiProfileSelectActivity;
import com.farmerbb.secondscreen.activity.NotificationSettingsActivity;
import com.farmerbb.secondscreen.service.DisplayConnectionService;
import com.farmerbb.secondscreen.service.SafeModeToggleService;
import com.farmerbb.secondscreen.ui.ModernAppPickerDialog;
import com.farmerbb.secondscreen.ui.UiStyle;
import com.farmerbb.secondscreen.util.ForkFeatures;
import com.farmerbb.secondscreen.util.U;
import com.google.android.material.switchmaterial.SwitchMaterial;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import rikka.shizuku.Shizuku;

// Modern OriginOS-MEMC inspired Settings screen:
// - 6 collapsible 24dp rounded category cards
// - Live search filter across titles & summaries
// - Floating LiquidGlass bottom filter bar (API 33+; translucent fallback below)
// - Modern searchable app/IME/launcher picker dialogs
// - Preserves ALL 32 preference keys, exact default values, dependencies, and
//   prefMain <-> prefNew save/cleanup semantics.
public final class SettingsFragment extends Fragment implements Shizuku.OnRequestPermissionResultListener {

    private static final int GROUP_ALL = 0;
    private static final int GROUP_AUTO = 1;
    private static final int GROUP_DISPLAY = 2;
    private static final int GROUP_SYSTEM = 3;

    boolean safeMode = false;
    boolean saveSettings;

    private UiStyle.Palette pal;
    private int currentGroup = GROUP_ALL;
    private int lastBottomInset = 0;
    private String searchQuery = "";
    private boolean initializedPrefs = false;

    private ViewGroup cardContainer;
    private TextView emptyView;
    private ScrollView scrollView;
    private FrameLayout glassBarHost;
    private final List<TextView> tabViews = new ArrayList<>();
    private final List<CategoryCard> categories = new ArrayList<>();
    private final Map<String, PrefRow> rowMap = new HashMap<>();

    public interface Listener {
        void showExpertModeDialog(CheckBoxPreference checkBoxPreference);
        void showSafeModeDialog(CheckBoxPreference checkBoxPreference);
    }

    Listener listener;

    private static final class CategoryCard {
        final int group;
        final LinearLayout card;
        final LinearLayout body;
        final ImageView chevron;
        final TextView countBadge;
        final List<PrefRow> rows = new ArrayList<>();
        boolean expanded;

        CategoryCard(int group, LinearLayout card, LinearLayout body,
                     ImageView chevron, TextView countBadge, boolean expanded) {
            this.group = group;
            this.card = card;
            this.body = body;
            this.chevron = chevron;
            this.countBadge = countBadge;
            this.expanded = expanded;
        }
    }

    private static final class PrefRow {
        final String key;
        final String dependency;
        final LinearLayout root;
        final TextView titleView;
        final TextView summaryView;
        final SwitchMaterial toggle; // null for action / list items
        final View dividerAbove;
        final boolean isList;
        final int entriesRes;
        final int valuesRes;
        String rawTitle;
        String rawSummary;

        PrefRow(String key, String dependency, LinearLayout root,
                TextView titleView, TextView summaryView, SwitchMaterial toggle,
                View dividerAbove, boolean isList, int entriesRes, int valuesRes) {
            this.key = key;
            this.dependency = dependency;
            this.root = root;
            this.titleView = titleView;
            this.summaryView = summaryView;
            this.toggle = toggle;
            this.dividerAbove = dividerAbove;
            this.isList = isList;
            this.entriesRes = entriesRes;
            this.valuesRes = valuesRes;
        }
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onAttach(Activity activity) {
        super.onAttach(activity);
        try {
            listener = (Listener) activity;
        } catch (ClassCastException e) {
            throw new ClassCastException(activity + " must implement Listener");
        }
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_settings_modern, container, false);
    }

    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        super.onActivityCreated(savedInstanceState);
        setRetainInstance(false);
        setHasOptionsMenu(true);

        Activity act = getActivity();
        if(act == null)
            return;
        if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP)
            act.setTitle(getResources().getString(R.string.action_settings));
        else
            act.setTitle(" " + getResources().getString(R.string.action_settings));

        if(act instanceof AppCompatActivity && ((AppCompatActivity) act).getSupportActionBar() != null)
            ((AppCompatActivity) act).getSupportActionBar().setDisplayHomeAsUpEnabled(true);
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Activity act = getActivity();
        if(act == null)
            return;
        pal = UiStyle.palette(act);

        scrollView = view.findViewById(R.id.settingsScroll);
        cardContainer = view.findViewById(R.id.settingsCardContainer);
        emptyView = view.findViewById(R.id.settingsEmpty);
        glassBarHost = view.findViewById(R.id.settingsGlassBarHost);

        // Large-screen cap (Android 16/17 sw600dp+)
        LinearLayout content = view.findViewById(R.id.settingsContent);
        if(UiStyle.isLargeScreen(act)) {
            int maxW = UiStyle.dp(act, 840);
            FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                    maxW, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER_HORIZONTAL);
            scrollView.setLayoutParams(slp);
            if(glassBarHost.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams glp = (FrameLayout.LayoutParams) glassBarHost.getLayoutParams();
                glp.width = UiStyle.dp(act, 800);
                glassBarHost.setLayoutParams(glp);
            }
        }
        content.setAlpha(1f);

        EditText searchInput = view.findViewById(R.id.settingsSearchInput);
        ImageView clearBtn = view.findViewById(R.id.settingsSearchClear);
        clearBtn.setOnClickListener(v -> searchInput.setText(""));
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                searchQuery = s != null ? s.toString().trim().toLowerCase(Locale.ROOT) : "";
                clearBtn.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
                applyFilters();
            }
        });

        setupGlassFilterBar(act);
        copyMainToNew();
        buildAllCategories(act);
        refreshAllValues();
        applyFilters();
        applyBottomInset(lastBottomInset);
    }

    private void copyMainToNew() {
        Activity act = getActivity();
        if(act == null || initializedPrefs)
            return;
        initializedPrefs = true;

        SharedPreferences prefMain = U.getPrefMain(act);
        SharedPreferences prefNew = U.getPrefNew(act);
        SharedPreferences.Editor editor = prefNew.edit();

        editor.putBoolean("safe_mode", prefMain.getBoolean("safe_mode", false));
        editor.putBoolean("hdmi", prefMain.getBoolean("hdmi", true));
        editor.putBoolean("expert_mode", prefMain.getBoolean("expert_mode", false));
        editor.putBoolean("force_backlight_off", prefMain.getBoolean("force_backlight_off", false));
        editor.putBoolean("tasker_enabled", prefMain.getBoolean("tasker_enabled", true));
        // Fork settings (all keys & defaults preserved verbatim)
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
        editor.putString(ForkFeatures.KEY_INPUT_TARGET, prefMain.getString(ForkFeatures.KEY_INPUT_TARGET, "auto"));
        editor.putBoolean(ForkFeatures.KEY_TV_SWITCH, prefMain.getBoolean(ForkFeatures.KEY_TV_SWITCH, false));
        editor.putString(ForkFeatures.KEY_TV_APPS, prefMain.getString(ForkFeatures.KEY_TV_APPS, ""));
        editor.putBoolean(ForkFeatures.KEY_USB_DONGLE, prefMain.getBoolean(ForkFeatures.KEY_USB_DONGLE, true));
        editor.putBoolean(ForkFeatures.KEY_USB_DONGLE_AUTO_OFF, prefMain.getBoolean(ForkFeatures.KEY_USB_DONGLE_AUTO_OFF, false));
        editor.putString(ForkFeatures.KEY_USB_DONGLE_VID_PID, ForkFeatures.getUsbDongleVidPid(prefMain));
        editor.apply();
    }

    @Override
    public void onStart() {
        super.onStart();
        if(!initializedPrefs) {
            copyMainToNew();
            refreshAllValues();
        }
        saveSettings = true;
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshAllValues();
    }

    @Override
    public void onStop() {
        super.onStop();
        if(saveSettings)
            saveSettings();
    }

    public void applyBottomInset(int bottomInsetPx) {
        lastBottomInset = bottomInsetPx;
        if(getView() == null || getActivity() == null)
            return;
        if(glassBarHost != null && glassBarHost.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) glassBarHost.getLayoutParams();
            lp.bottomMargin = UiStyle.dp(getActivity(), 20) + bottomInsetPx;
            glassBarHost.setLayoutParams(lp);
        }
        View content = getView().findViewById(R.id.settingsContent);
        if(content != null) {
            content.setPadding(content.getPaddingLeft(), content.getPaddingTop(),
                    content.getPaddingRight(),
                    UiStyle.dp(getActivity(), 112) + bottomInsetPx);
        }
    }

    private void setupGlassFilterBar(Activity act) {
        glassBarHost.removeAllViews();
        tabViews.clear();

        View glassBg = UiStyle.createGlassSurface(act, scrollView, pal, 31f, false);
        glassBarHost.addView(glassBg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout navRow = new LinearLayout(act);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        navRow.setGravity(Gravity.CENTER_VERTICAL);
        navRow.setElevation(UiStyle.dp(act, 9));
        navRow.setPadding(UiStyle.dp(act, 6), UiStyle.dp(act, 4),
                UiStyle.dp(act, 6), UiStyle.dp(act, 4));

        String[] labels = {
                getString(R.string.ui_filter_all),
                getString(R.string.ui_cat_connection_short),
                getString(R.string.ui_cat_display_short),
                getString(R.string.ui_cat_safety_short)
        };
        for(int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView tv = new TextView(act);
            tv.setText(labels[i]);
            tv.setTextSize(13f);
            tv.setGravity(Gravity.CENTER);
            tv.setMaxLines(1);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            tv.setOnClickListener(v -> {
                if(currentGroup != idx) {
                    currentGroup = idx;
                    updateTabStyles();
                    if(scrollView != null)
                        scrollView.smoothScrollTo(0, 0);
                    applyFilters();
                }
            });
            UiStyle.attachPressScale(tv);
            tabViews.add(tv);
            navRow.addView(tv, new LinearLayout.LayoutParams(
                    0, UiStyle.dp(act, 50), 1f));
        }
        glassBarHost.addView(navRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        updateTabStyles();
    }

    private void updateTabStyles() {
        Activity act = getActivity();
        if(act == null)
            return;
        for(int i = 0; i < tabViews.size(); i++) {
            TextView tv = tabViews.get(i);
            boolean active = (i == currentGroup);
            if(active) {
                tv.setTextColor(pal.onPrimaryContainer);
                tv.setTypeface(Typeface.DEFAULT_BOLD);
                tv.setBackground(UiStyle.roundBg(act,
                        UiStyle.alpha(pal.primaryContainer, pal.dark ? 215 : 230), 25f, 0));
            } else {
                tv.setTextColor(pal.textSub);
                tv.setTypeface(Typeface.DEFAULT);
                tv.setBackground(UiStyle.rippleBg(act, Color.TRANSPARENT, 25f, 0,
                        UiStyle.alpha(pal.primary, 36)));
            }
        }
    }

    private void buildAllCategories(Activity act) {
        cardContainer.removeAllViews();
        categories.clear();
        rowMap.clear();

        // 1. General & Appearance (3 keys)
        CategoryCard cGeneral = createCategoryCard(act, GROUP_SYSTEM,
                R.drawable.ic_tune_modern, getString(R.string.ui_cat_general), true);
        addListRow(act, cGeneral, ForkFeatures.KEY_THEME_MODE, null,
                R.string.fork_theme_title, R.array.fork_theme_entries, R.array.fork_theme_values);
        addActionRow(act, cGeneral, "notification_settings", null,
                R.string.notification_settings, 0);
        addSwitchRow(act, cGeneral, "tasker_enabled", null,
                R.string.pref_title_tasker_enabled, R.string.pref_summary_tasker_enabled, true);

        // 2. Connection & Automation (5 keys)
        CategoryCard cConn = createCategoryCard(act, GROUP_AUTO,
                R.drawable.ic_bolt_modern, getString(R.string.ui_cat_connection), true);
        addSwitchRow(act, cConn, "hdmi", null,
                R.string.pref_title_hdmi, R.string.hdmi_checkbox, true);
        addActionRow(act, cConn, "hdmi_select_profile", "hdmi",
                R.string.pref_title_hdmi_select_profile, 0);
        addSwitchRow(act, cConn, ForkFeatures.KEY_FULL_AUTO, "hdmi",
                R.string.fork_full_auto_title, R.string.fork_full_auto_summary, false);
        addActionRow(act, cConn, "fork_display_profile_assign", null,
                R.string.fork_display_profile_title, R.string.fork_display_profile_summary);
        addActionRow(act, cConn, "fork_autolaunch_select", null,
                R.string.fork_autolaunch_title, 0);

        // 3. Display & Black Screen (7 keys)
        CategoryCard cDisplay = createCategoryCard(act, GROUP_DISPLAY,
                R.drawable.ic_display_modern, getString(R.string.ui_cat_display), true);
        addListRow(act, cDisplay, ForkFeatures.KEY_DISPLAY_TARGET, null,
                R.string.fork_display_target_title, R.array.fork_display_target_entries, R.array.fork_display_target_values);
        addListRow(act, cDisplay, ForkFeatures.KEY_OVERSCAN_EXPAND, null,
                R.string.fork_overscan_expand_title, R.array.fork_overscan_expand_entries, R.array.fork_overscan_expand_values);
        addListRow(act, cDisplay, ForkFeatures.KEY_AUDIO_OUTPUT, null,
                R.string.fork_audio_output_title, R.array.fork_audio_output_entries, R.array.fork_audio_output_values);
        addSwitchRow(act, cDisplay, ForkFeatures.KEY_BLACK_AUTO, null,
                R.string.fork_black_auto_title, R.string.fork_black_auto_summary, false);
        addListRow(act, cDisplay, ForkFeatures.KEY_BLACK_MODE, ForkFeatures.KEY_BLACK_AUTO,
                R.string.fork_black_mode_title, R.array.fork_black_mode_entries, R.array.fork_black_mode_values);
        addSwitchRow(act, cDisplay, ForkFeatures.KEY_TOUCH_GUARD, null,
                R.string.fork_touch_guard_title, R.string.fork_touch_guard_summary, false);
        addListRow(act, cDisplay, ForkFeatures.KEY_BLACK_FAILSAFE_HOURS, null,
                R.string.fork_black_failsafe_title, R.array.fork_black_failsafe_entries, R.array.fork_black_failsafe_values);

        // 4. Input & Launcher (7 keys)
        CategoryCard cInput = createCategoryCard(act, GROUP_DISPLAY,
                R.drawable.ic_keyboard_modern, getString(R.string.ui_cat_input), true);
        addSwitchRow(act, cInput, ForkFeatures.KEY_IME_SWITCH, null,
                R.string.fork_ime_switch_title, R.string.fork_ime_switch_summary, false);
        addActionRow(act, cInput, "fork_ime_select", ForkFeatures.KEY_IME_SWITCH,
                R.string.fork_ime_select_title, 0);
        addSwitchRow(act, cInput, ForkFeatures.KEY_LAUNCHER_SWITCH, null,
                R.string.fork_launcher_switch_title, R.string.fork_launcher_switch_summary, false);
        addActionRow(act, cInput, "fork_launcher_select", ForkFeatures.KEY_LAUNCHER_SWITCH,
                R.string.fork_launcher_select_title, 0);
        addSwitchRow(act, cInput, ForkFeatures.KEY_INPUT_OPT, null,
                R.string.fork_input_opt_title, R.string.fork_input_opt_summary, false);
        addListRow(act, cInput, ForkFeatures.KEY_POINTER_SPEED, ForkFeatures.KEY_INPUT_OPT,
                R.string.fork_pointer_speed_title, R.array.fork_pointer_speed_entries, R.array.fork_pointer_speed_values);
        addListRow(act, cInput, ForkFeatures.KEY_INPUT_TARGET, null,
                R.string.fork_input_target_title, R.array.fork_input_target_entries, R.array.fork_input_target_values);

        // 5. TV Mode & USB Dongle (5 keys)
        CategoryCard cTv = createCategoryCard(act, GROUP_AUTO,
                R.drawable.ic_tv_modern, getString(R.string.ui_cat_tv_usb), true);
        addSwitchRow(act, cTv, ForkFeatures.KEY_TV_SWITCH, null,
                R.string.fork_tv_switch_title, R.string.fork_tv_switch_summary, false);
        addActionRow(act, cTv, "fork_tv_apps_select", ForkFeatures.KEY_TV_SWITCH,
                R.string.fork_tv_apps_title, 0);
        addSwitchRow(act, cTv, ForkFeatures.KEY_USB_DONGLE, null,
                R.string.fork_usb_dongle_title, R.string.fork_usb_dongle_summary, true);
        addSwitchRow(act, cTv, ForkFeatures.KEY_USB_DONGLE_AUTO_OFF, ForkFeatures.KEY_USB_DONGLE,
                R.string.fork_usb_dongle_auto_off_title, R.string.fork_usb_dongle_auto_off_summary, false);
        addActionRow(act, cTv, "fork_usb_dongle_vid_pid", ForkFeatures.KEY_USB_DONGLE,
                R.string.fork_usb_dongle_id_title, 0);

        // 6. Safety, Power & Advanced (5 keys)
        CategoryCard cSafety = createCategoryCard(act, GROUP_SYSTEM,
                R.drawable.ic_shield_modern, getString(R.string.ui_cat_safety), true);
        addSwitchRow(act, cSafety, "safe_mode", null,
                R.string.pref_title_safe_mode, R.string.pref_description_safe_mode, false);
        addSwitchRow(act, cSafety, ForkFeatures.KEY_CHARGE_LIMIT, null,
                R.string.fork_charge_limit_title, R.string.fork_charge_limit_summary, false);
        addActionRow(act, cSafety, "fork_exact_alarm", null,
                R.string.fork_exact_alarm_title, 0);
        addSwitchRow(act, cSafety, "expert_mode", null,
                R.string.expert_mode, R.string.expert_mode_summary, false);
        addSwitchRow(act, cSafety, "force_backlight_off", "expert_mode",
                R.string.force_backlight_off, R.string.force_backlight_off_description, false);

        for(int i = 0; i < categories.size(); i++) {
            CategoryCard c = categories.get(i);
            c.countBadge.setText(String.valueOf(c.rows.size()));
            UiStyle.animateCardEnter(c.card, i);
        }
    }

    private CategoryCard createCategoryCard(Activity act, int group, int iconRes,
                                            String title, boolean startExpanded) {
        LinearLayout card = new LinearLayout(act);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiStyle.roundBg(act, pal.card, 24f, UiStyle.alpha(pal.outline, 90)));
        card.setElevation(UiStyle.dp(act, 1));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.bottomMargin = UiStyle.dp(act, 12);
        card.setLayoutParams(cardLp);

        // Header row (clickable to expand/collapse)
        LinearLayout header = new LinearLayout(act);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(UiStyle.dp(act, 16), UiStyle.dp(act, 14),
                UiStyle.dp(act, 16), UiStyle.dp(act, 14));
        header.setBackground(UiStyle.rippleBg(act, Color.TRANSPARENT, 24f, 0,
                UiStyle.alpha(pal.primary, 30)));

        ImageView icon = new ImageView(act);
        icon.setImageResource(iconRes);
        icon.setColorFilter(pal.primary);
        header.addView(icon, new LinearLayout.LayoutParams(
                UiStyle.dp(act, 22), UiStyle.dp(act, 22)));

        TextView titleTv = new TextView(act);
        titleTv.setText(title);
        titleTv.setTextSize(14f);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleTv.setTextColor(pal.primary);
        titleTv.setLetterSpacing(0.02f);
        titleTv.setPadding(UiStyle.dp(act, 12), 0, UiStyle.dp(act, 8), 0);
        header.addView(titleTv, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView badge = new TextView(act);
        badge.setTextSize(11f);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setTextColor(pal.onPrimaryContainer);
        badge.setBackground(UiStyle.roundBg(act, pal.primaryContainer, 24f, 0));
        badge.setPadding(UiStyle.dp(act, 8), UiStyle.dp(act, 2),
                UiStyle.dp(act, 8), UiStyle.dp(act, 2));
        LinearLayout.LayoutParams badgeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        badgeLp.setMarginEnd(UiStyle.dp(act, 8));
        header.addView(badge, badgeLp);

        ImageView chevron = new ImageView(act);
        chevron.setImageResource(R.drawable.ic_chevron_down_modern);
        chevron.setColorFilter(pal.textSub);
        chevron.setRotation(startExpanded ? 180f : 0f);
        header.addView(chevron, new LinearLayout.LayoutParams(
                UiStyle.dp(act, 20), UiStyle.dp(act, 20)));

        LinearLayout body = new LinearLayout(act);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setVisibility(startExpanded ? View.VISIBLE : View.GONE);
        body.setPadding(UiStyle.dp(act, 4), 0, UiStyle.dp(act, 4), UiStyle.dp(act, 8));

        final CategoryCard cat = new CategoryCard(group, card, body, chevron, badge, startExpanded);
        header.setOnClickListener(v -> {
            cat.expanded = !cat.expanded;
            beginTransition();
            cat.body.setVisibility(cat.expanded ? View.VISIBLE : View.GONE);
            cat.chevron.animate().rotation(cat.expanded ? 180f : 0f).setDuration(200).start();
        });

        card.addView(header);
        card.addView(body);
        cardContainer.addView(card);
        categories.add(cat);
        return cat;
    }

    private View makeRowDivider(Activity act) {
        View d = new View(act);
        d.setBackgroundColor(UiStyle.alpha(pal.outline, 70));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.setMarginStart(UiStyle.dp(act, 16));
        lp.setMarginEnd(UiStyle.dp(act, 16));
        d.setLayoutParams(lp);
        return d;
    }

    private void addSwitchRow(Activity act, CategoryCard cat, String key, String dependency,
                              int titleRes, int summaryRes, boolean defVal) {
        View divider = makeRowDivider(act);
        cat.body.addView(divider);

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiStyle.dp(act, 14), UiStyle.dp(act, 12),
                UiStyle.dp(act, 12), UiStyle.dp(act, 12));
        row.setBackground(UiStyle.rippleBg(act, Color.TRANSPARENT, 16f, 0,
                UiStyle.alpha(pal.primary, 32)));

        LinearLayout texts = new LinearLayout(act);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(0, 0, UiStyle.dp(act, 12), 0);

        TextView titleTv = new TextView(act);
        titleTv.setText(titleRes);
        titleTv.setTextSize(15f);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleTv.setTextColor(pal.text);
        texts.addView(titleTv);

        TextView summaryTv = new TextView(act);
        if(summaryRes != 0) {
            summaryTv.setText(summaryRes);
            summaryTv.setVisibility(View.VISIBLE);
        } else {
            summaryTv.setVisibility(View.GONE);
        }
        summaryTv.setTextSize(12.5f);
        summaryTv.setTextColor(pal.textSub);
        summaryTv.setPadding(0, UiStyle.dp(act, 2), 0, 0);
        texts.addView(summaryTv);

        row.addView(texts, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        SwitchMaterial sw = new SwitchMaterial(act);
        sw.setChecked(U.getPrefNew(act).getBoolean(key, defVal));
        sw.setClickable(false);
        sw.setFocusable(false);
        row.addView(sw);

        PrefRow pr = new PrefRow(key, dependency, row, titleTv, summaryTv, sw, divider, false, 0, 0);
        pr.rawTitle = getString(titleRes);
        pr.rawSummary = summaryRes != 0 ? getString(summaryRes) : "";

        row.setOnClickListener(v -> handleSwitchClick(pr, defVal));
        UiStyle.attachPressScale(row);

        cat.body.addView(row);
        cat.rows.add(pr);
        rowMap.put(key, pr);
    }

    private void addActionRow(Activity act, CategoryCard cat, String key, String dependency,
                              int titleRes, int summaryRes) {
        View divider = makeRowDivider(act);
        cat.body.addView(divider);

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiStyle.dp(act, 14), UiStyle.dp(act, 12),
                UiStyle.dp(act, 12), UiStyle.dp(act, 12));
        row.setBackground(UiStyle.rippleBg(act, Color.TRANSPARENT, 16f, 0,
                UiStyle.alpha(pal.primary, 32)));

        LinearLayout texts = new LinearLayout(act);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(0, 0, UiStyle.dp(act, 8), 0);

        TextView titleTv = new TextView(act);
        titleTv.setText(titleRes);
        titleTv.setTextSize(15f);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleTv.setTextColor(pal.text);
        texts.addView(titleTv);

        TextView summaryTv = new TextView(act);
        if(summaryRes != 0) {
            summaryTv.setText(summaryRes);
            summaryTv.setVisibility(View.VISIBLE);
        } else {
            summaryTv.setVisibility(View.GONE);
        }
        summaryTv.setTextSize(12.5f);
        summaryTv.setTextColor(pal.textSub);
        summaryTv.setPadding(0, UiStyle.dp(act, 2), 0, 0);
        texts.addView(summaryTv);

        row.addView(texts, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView chev = new ImageView(act);
        chev.setImageResource(R.drawable.ic_chevron_right_modern);
        chev.setColorFilter(pal.textSub);
        row.addView(chev, new LinearLayout.LayoutParams(
                UiStyle.dp(act, 20), UiStyle.dp(act, 20)));

        PrefRow pr = new PrefRow(key, dependency, row, titleTv, summaryTv, null, divider, false, 0, 0);
        pr.rawTitle = getString(titleRes);
        pr.rawSummary = summaryRes != 0 ? getString(summaryRes) : "";

        row.setOnClickListener(v -> handleActionClick(key));
        UiStyle.attachPressScale(row);

        cat.body.addView(row);
        cat.rows.add(pr);
        rowMap.put(key, pr);
    }

    private void addListRow(Activity act, CategoryCard cat, String key, String dependency,
                            int titleRes, int entriesRes, int valuesRes) {
        View divider = makeRowDivider(act);
        cat.body.addView(divider);

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(UiStyle.dp(act, 14), UiStyle.dp(act, 12),
                UiStyle.dp(act, 12), UiStyle.dp(act, 12));
        row.setBackground(UiStyle.rippleBg(act, Color.TRANSPARENT, 16f, 0,
                UiStyle.alpha(pal.primary, 32)));

        LinearLayout texts = new LinearLayout(act);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(0, 0, UiStyle.dp(act, 8), 0);

        TextView titleTv = new TextView(act);
        titleTv.setText(titleRes);
        titleTv.setTextSize(15f);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleTv.setTextColor(pal.text);
        texts.addView(titleTv);

        TextView summaryTv = new TextView(act);
        summaryTv.setTextSize(12.5f);
        summaryTv.setTextColor(pal.primary);
        summaryTv.setPadding(0, UiStyle.dp(act, 2), 0, 0);
        texts.addView(summaryTv);

        row.addView(texts, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        ImageView chev = new ImageView(act);
        chev.setImageResource(R.drawable.ic_chevron_down_modern);
        chev.setColorFilter(pal.textSub);
        row.addView(chev, new LinearLayout.LayoutParams(
                UiStyle.dp(act, 18), UiStyle.dp(act, 18)));

        PrefRow pr = new PrefRow(key, dependency, row, titleTv, summaryTv, null,
                divider, true, entriesRes, valuesRes);
        pr.rawTitle = getString(titleRes);
        pr.rawSummary = "";

        row.setOnClickListener(v -> showListDialog(pr));
        UiStyle.attachPressScale(row);

        cat.body.addView(row);
        cat.rows.add(pr);
        rowMap.put(key, pr);
    }

    private void handleSwitchClick(PrefRow pr, boolean defVal) {
        Activity act = getActivity();
        if(act == null)
            return;
        SharedPreferences prefNew = U.getPrefNew(act);
        boolean next = !prefNew.getBoolean(pr.key, defVal);

        if("safe_mode".equals(pr.key)) {
            if(!next) {
                prefNew.edit().putBoolean("safe_mode", true).apply();
                if(pr.toggle != null) pr.toggle.setChecked(true);
                listener.showSafeModeDialog(null);
            } else {
                prefNew.edit().putBoolean("safe_mode", true).apply();
                if(pr.toggle != null) pr.toggle.setChecked(true);
                safeModePrefChanged();
            }
            return;
        }
        if("expert_mode".equals(pr.key)) {
            if(next) {
                prefNew.edit().putBoolean("expert_mode", false).apply();
                if(pr.toggle != null) pr.toggle.setChecked(false);
                listener.showExpertModeDialog(null);
            } else {
                prefNew.edit().putBoolean("expert_mode", false).apply();
                if(pr.toggle != null) pr.toggle.setChecked(false);
                refreshDependencies();
            }
            return;
        }

        prefNew.edit().putBoolean(pr.key, next).apply();
        if(pr.toggle != null)
            pr.toggle.setChecked(next);

        if(ForkFeatures.KEY_USB_DONGLE.equals(pr.key)) {
            U.getPrefMain(act).edit().putBoolean(ForkFeatures.KEY_USB_DONGLE, next).apply();
            ForkFeatures.syncUsbDongleAsync(act, true);
        } else if(ForkFeatures.KEY_USB_DONGLE_AUTO_OFF.equals(pr.key)) {
            U.getPrefMain(act).edit().putBoolean(ForkFeatures.KEY_USB_DONGLE_AUTO_OFF, next).apply();
            ForkFeatures.syncUsbDongleAsync(act, false);
        } else if((ForkFeatures.KEY_IME_SWITCH.equals(pr.key)
                || ForkFeatures.KEY_LAUNCHER_SWITCH.equals(pr.key)) && next) {
            requestShizukuIfNeeded();
        }
        refreshDependencies();
    }

    private void handleActionClick(String key) {
        Activity act = getActivity();
        if(act == null)
            return;
        switch(key) {
            case "hdmi_select_profile":
                if(U.getNumOfFiles(act.getFilesDir()) == 0)
                    U.showToast(act, R.string.no_profiles_found);
                else
                    startActivity(new Intent(act, HdmiProfileSelectActivity.class));
                break;
            case "notification_settings":
                startActivity(new Intent(act, NotificationSettingsActivity.class));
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
            case "fork_usb_dongle_vid_pid":
                showUsbDongleVidPidDialog();
                break;
            case "fork_exact_alarm":
                if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    try {
                        Intent i = new Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                android.net.Uri.parse("package:" + act.getPackageName()));
                        startActivity(i);
                    } catch (Throwable ignored) {}
                }
                break;
        }
    }

    private void refreshAllValues() {
        Activity act = getActivity();
        if(act == null || rowMap.isEmpty())
            return;
        SharedPreferences prefMain = U.getPrefMain(act);
        SharedPreferences prefNew = U.getPrefNew(act);
        PackageManager pm = act.getPackageManager();

        // Update switch states and list summaries
        for(PrefRow pr : rowMap.values()) {
            if(pr.toggle != null) {
                boolean def = "hdmi".equals(pr.key)
                        || "tasker_enabled".equals(pr.key)
                        || ForkFeatures.KEY_USB_DONGLE.equals(pr.key);
                pr.toggle.setChecked(prefNew.getBoolean(pr.key, def));
            }
            if(pr.isList) {
                String defVal = getListDefault(pr.key);
                String cur = prefNew.getString(pr.key, defVal);
                String[] entries = getResources().getStringArray(pr.entriesRes);
                String[] values = getResources().getStringArray(pr.valuesRes);
                String label = cur;
                for(int i = 0; i < values.length && i < entries.length; i++) {
                    if(values[i].equals(cur)) {
                        label = entries[i];
                        break;
                    }
                }
                setSummary(pr, label);
            }
        }

        // hdmi_select_profile
        PrefRow hdmiProf = rowMap.get("hdmi_select_profile");
        if(hdmiProf != null) {
            String target = prefMain.getString("hdmi_load_profile", "show_list");
            String summary = getString(R.string.show_list);
            if(!"show_list".equals(target)) {
                File f = new File(act.getFilesDir() + File.separator + target);
                if(f.exists()) {
                    try {
                        summary = getString(R.string.action_load, U.getProfileTitle(act, target));
                    } catch (IOException ignored) {}
                }
            }
            setSummary(hdmiProf, summary);
        }

        // IME
        PrefRow imeRow = rowMap.get("fork_ime_select");
        if(imeRow != null) {
            String imeTarget = prefNew.getString(ForkFeatures.KEY_IME_TARGET, null);
            String imeSummary = getString(R.string.fork_not_selected);
            if(imeTarget != null) {
                for(InputMethodInfo info : ForkFeatures.listInputMethods(act)) {
                    if(info.getId().equals(imeTarget)) {
                        imeSummary = info.loadLabel(pm).toString();
                        break;
                    }
                }
            }
            setSummary(imeRow, imeSummary);
        }

        // Launcher
        PrefRow launcherRow = rowMap.get("fork_launcher_select");
        if(launcherRow != null) {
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
            setSummary(launcherRow, launcherSummary);
        }

        // Autolaunch
        PrefRow autoRow = rowMap.get("fork_autolaunch_select");
        if(autoRow != null) {
            String pkg = prefNew.getString(ForkFeatures.KEY_AUTOLAUNCH_PKG, "");
            String summary = getString(R.string.fork_none);
            if(pkg != null && !pkg.isEmpty()) {
                try {
                    summary = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
                } catch (PackageManager.NameNotFoundException e) {
                    summary = pkg;
                }
            }
            setSummary(autoRow, summary);
        }

        // Last display
        PrefRow dispRow = rowMap.get("fork_display_profile_assign");
        if(dispRow != null) {
            String lastDisplay = prefMain.getString(ForkFeatures.KEY_LAST_DISPLAY_NAME, null);
            setSummary(dispRow, lastDisplay != null
                    ? lastDisplay : getString(R.string.fork_display_profile_summary));
        }

        // TV apps
        PrefRow tvRow = rowMap.get("fork_tv_apps_select");
        if(tvRow != null) {
            List<String> tvApps = ForkFeatures.getTvApps(prefNew);
            String tvSummary;
            if(tvApps.isEmpty()) {
                tvSummary = getString(R.string.fork_not_selected);
            } else {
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
            tvSummary += "\n" + getString(ForkFeatures.tvModuleInstalled(act)
                    ? R.string.fork_tv_module_found : R.string.fork_tv_module_missing);
            setSummary(tvRow, tvSummary);
        }

        // USB dongle status
        PrefRow dongleRow = rowMap.get(ForkFeatures.KEY_USB_DONGLE);
        if(dongleRow != null) {
            if(ForkFeatures.usbDongleEnabled(act)
                    && !prefMain.getBoolean(ForkFeatures.KEY_USB_DONGLE_ROOT_OK, true))
                setSummary(dongleRow, getString(R.string.fork_usb_dongle_no_root_summary));
            else
                setSummary(dongleRow, getString(R.string.fork_usb_dongle_summary));
        }

        PrefRow dongleIdRow = rowMap.get("fork_usb_dongle_vid_pid");
        if(dongleIdRow != null)
            setSummary(dongleIdRow, ForkFeatures.getUsbDongleVidPid(prefMain));

        // Exact alarm status
        PrefRow alarmRow = rowMap.get("fork_exact_alarm");
        if(alarmRow != null) {
            if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                AlarmManager am = (AlarmManager) act.getSystemService(Context.ALARM_SERVICE);
                boolean granted = am != null && am.canScheduleExactAlarms();
                alarmRow.root.setEnabled(true);
                alarmRow.root.setAlpha(1f);
                setSummary(alarmRow, getString(granted
                        ? R.string.fork_exact_alarm_granted : R.string.fork_exact_alarm_denied));
            } else {
                alarmRow.root.setEnabled(false);
                alarmRow.root.setAlpha(0.45f);
                setSummary(alarmRow, getString(R.string.fork_exact_alarm_not_needed));
            }
        }

        refreshDependencies();
    }

    private void refreshDependencies() {
        Activity act = getActivity();
        if(act == null)
            return;
        SharedPreferences prefNew = U.getPrefNew(act);
        for(PrefRow pr : rowMap.values()) {
            boolean enabled = true;
            if(pr.dependency != null) {
                boolean depDef = "hdmi".equals(pr.dependency)
                        || ForkFeatures.KEY_USB_DONGLE.equals(pr.dependency);
                enabled = prefNew.getBoolean(pr.dependency, depDef);
            }
            if(ForkFeatures.KEY_BLACK_AUTO.equals(pr.key) && !ForkFeatures.blackModeSupported()) {
                enabled = false;
                setSummary(pr, getString(R.string.fork_black_unsupported));
            }
            if("fork_exact_alarm".equals(pr.key) && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                enabled = false;
            }
            pr.root.setEnabled(enabled);
            pr.root.setAlpha(enabled ? 1f : 0.45f);
            if(pr.toggle != null)
                pr.toggle.setEnabled(enabled);
        }
    }

    private void setSummary(PrefRow pr, String text) {
        pr.rawSummary = text != null ? text : "";
        if(pr.rawSummary.isEmpty()) {
            pr.summaryView.setVisibility(View.GONE);
        } else {
            pr.summaryView.setText(pr.rawSummary);
            pr.summaryView.setVisibility(View.VISIBLE);
        }
    }

    private String getListDefault(String key) {
        switch(key) {
            case ForkFeatures.KEY_THEME_MODE: return "system";
            case ForkFeatures.KEY_BLACK_MODE: return "clock";
            case ForkFeatures.KEY_AUDIO_OUTPUT:
            case ForkFeatures.KEY_DISPLAY_TARGET:
            case ForkFeatures.KEY_INPUT_TARGET: return "auto";
            case ForkFeatures.KEY_OVERSCAN_EXPAND:
            case ForkFeatures.KEY_BLACK_FAILSAFE_HOURS:
            case ForkFeatures.KEY_POINTER_SPEED: return "0";
            default: return "";
        }
    }

    private void beginTransition() {
        if(cardContainer == null)
            return;
        AutoTransition t = new AutoTransition();
        t.setDuration(200);
        TransitionManager.beginDelayedTransition(cardContainer, t);
    }

    private void applyFilters() {
        beginTransition();
        int visibleCats = 0;
        boolean searching = !searchQuery.isEmpty();
        for(CategoryCard cat : categories) {
            boolean groupMatches = (currentGroup == GROUP_ALL || cat.group == currentGroup);
            if(!groupMatches && !searching) {
                cat.card.setVisibility(View.GONE);
                continue;
            }
            int visibleRows = 0;
            for(PrefRow pr : cat.rows) {
                boolean match = !searching
                        || pr.rawTitle.toLowerCase(Locale.ROOT).contains(searchQuery)
                        || pr.rawSummary.toLowerCase(Locale.ROOT).contains(searchQuery)
                        || pr.key.toLowerCase(Locale.ROOT).contains(searchQuery);
                int vis = match ? View.VISIBLE : View.GONE;
                pr.root.setVisibility(vis);
                if(pr.dividerAbove != null)
                    pr.dividerAbove.setVisibility(match && visibleRows > 0 ? View.VISIBLE : View.GONE);
                if(match) visibleRows++;
            }
            if(visibleRows > 0) {
                cat.card.setVisibility(View.VISIBLE);
                cat.countBadge.setText(String.valueOf(visibleRows));
                if(searching) {
                    cat.body.setVisibility(View.VISIBLE);
                    cat.chevron.setRotation(180f);
                } else {
                    cat.body.setVisibility(cat.expanded ? View.VISIBLE : View.GONE);
                    cat.chevron.setRotation(cat.expanded ? 180f : 0f);
                }
                visibleCats++;
            } else {
                cat.card.setVisibility(View.GONE);
            }
        }
        emptyView.setVisibility(visibleCats == 0 ? View.VISIBLE : View.GONE);
    }

    // ---- Modern rounded sheet dialogs ----

    private Dialog createSheetDialog(Activity act, String title, View content,
                                     String neutralText, Runnable neutralAction,
                                     String positiveText, Runnable positiveAction) {
        Dialog dialog = new Dialog(act);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout sheet = new LinearLayout(act);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(UiStyle.roundBg(act, pal.card, 28f, UiStyle.alpha(pal.outline, 90)));
        sheet.setPadding(UiStyle.dp(act, 20), UiStyle.dp(act, 12),
                UiStyle.dp(act, 20), UiStyle.dp(act, 16));

        View handle = new View(act);
        handle.setBackground(UiStyle.roundBg(act, UiStyle.alpha(pal.outline, 150), 3f, 0));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                UiStyle.dp(act, 40), UiStyle.dp(act, 5));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = UiStyle.dp(act, 14);
        sheet.addView(handle, hlp);

        TextView titleTv = new TextView(act);
        titleTv.setText(title);
        titleTv.setTextSize(19f);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleTv.setTextColor(pal.text);
        titleTv.setPadding(UiStyle.dp(act, 2), 0, UiStyle.dp(act, 2), UiStyle.dp(act, 12));
        sheet.addView(titleTv);

        sheet.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout btnRow = new LinearLayout(act);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setGravity(Gravity.END);
        LinearLayout.LayoutParams brLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        brLp.topMargin = UiStyle.dp(act, 14);

        if(neutralText != null && neutralAction != null) {
            Button nb = makeSheetBtn(act, neutralText, false);
            nb.setOnClickListener(v -> {
                neutralAction.run();
                dialog.dismiss();
            });
            btnRow.addView(nb);
            View spacer = new View(act);
            btnRow.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        }

        Button cb = makeSheetBtn(act, getString(R.string.action_cancel), false);
        cb.setOnClickListener(v -> dialog.dismiss());
        btnRow.addView(cb);

        if(positiveText != null && positiveAction != null) {
            Button pb = makeSheetBtn(act, positiveText, true);
            LinearLayout.LayoutParams pLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            pLp.setMarginStart(UiStyle.dp(act, 8));
            pb.setOnClickListener(v -> positiveAction.run());
            btnRow.addView(pb, pLp);
        }
        sheet.addView(btnRow, brLp);

        dialog.setContentView(sheet);
        Window w = dialog.getWindow();
        if(w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            DisplayMetrics dm = act.getResources().getDisplayMetrics();
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = UiStyle.isLargeScreen(act)
                    ? Math.min(UiStyle.dp(act, 520), (int) (dm.widthPixels * 0.85f))
                    : (int) (dm.widthPixels * 0.94f);
            lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            lp.y = UiStyle.dp(act, 16);
            w.setAttributes(lp);
        }
        sheet.setAlpha(0f);
        sheet.setTranslationY(UiStyle.dp(act, 24));
        dialog.show();
        sheet.animate().alpha(1f).translationY(0f).setDuration(220).start();
        return dialog;
    }

    private Button makeSheetBtn(Activity act, String text, boolean primary) {
        Button b = new Button(act);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(14f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setStateListAnimator(null);
        b.setMinHeight(UiStyle.dp(act, 44));
        b.setPadding(UiStyle.dp(act, 18), 0, UiStyle.dp(act, 18), 0);
        if(primary) {
            b.setTextColor(pal.onPrimary);
            b.setBackground(UiStyle.rippleBg(act, pal.primary, 16f, 0,
                    UiStyle.alpha(Color.WHITE, 60)));
        } else {
            b.setTextColor(pal.primary);
            b.setBackground(UiStyle.rippleBg(act, Color.TRANSPARENT, 16f,
                    UiStyle.alpha(pal.outline, 130), UiStyle.alpha(pal.primary, 36)));
        }
        UiStyle.attachPressScale(b);
        return b;
    }

    private void showListDialog(PrefRow pr) {
        Activity act = getActivity();
        if(act == null)
            return;
        String[] entries = getResources().getStringArray(pr.entriesRes);
        String[] values = getResources().getStringArray(pr.valuesRes);
        String cur = U.getPrefNew(act).getString(pr.key, getListDefault(pr.key));

        LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];

        for(int i = 0; i < entries.length && i < values.length; i++) {
            final String val = values[i];
            final String entry = entries[i];
            boolean sel = val.equals(cur);

            LinearLayout item = new LinearLayout(act);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(UiStyle.dp(act, 14), UiStyle.dp(act, 12),
                    UiStyle.dp(act, 14), UiStyle.dp(act, 12));
            item.setBackground(UiStyle.rippleBg(act,
                    sel ? pal.primaryContainer : pal.cardAlt, 16f,
                    sel ? UiStyle.alpha(pal.primary, 120) : 0,
                    UiStyle.alpha(pal.primary, 36)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = UiStyle.dp(act, 8);

            TextView tv = new TextView(act);
            tv.setText(entry);
            tv.setTextSize(15f);
            tv.setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            tv.setTextColor(sel ? pal.onPrimaryContainer : pal.text);
            item.addView(tv, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if(sel) {
                ImageView check = new ImageView(act);
                check.setImageResource(R.drawable.ic_check_circle_modern);
                check.setColorFilter(pal.primary);
                item.addView(check, new LinearLayout.LayoutParams(
                        UiStyle.dp(act, 20), UiStyle.dp(act, 20)));
            }

            item.setOnClickListener(v -> {
                U.getPrefNew(act).edit().putString(pr.key, val).apply();
                if(ForkFeatures.KEY_AUDIO_OUTPUT.equals(pr.key)) {
                    U.getPrefMain(act).edit().putString(ForkFeatures.KEY_AUDIO_OUTPUT, val).apply();
                    ForkFeatures.applyAudioOutput(act);
                } else if(ForkFeatures.KEY_THEME_MODE.equals(pr.key)) {
                    U.getPrefMain(act).edit().putString(ForkFeatures.KEY_THEME_MODE, val).apply();
                    if("light".equals(val))
                        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
                    else if("dark".equals(val))
                        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
                    else
                        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
                }
                setSummary(pr, entry);
                if(holder[0] != null)
                    holder[0].dismiss();
            });
            UiStyle.attachPressScale(item);
            list.addView(item, lp);
        }

        ScrollView sv = new ScrollView(act);
        sv.addView(list);
        holder[0] = createSheetDialog(act, pr.rawTitle, sv, null, null, null, null);
    }

    private void showImeSelectDialog() {
        Activity act = getActivity();
        if(act == null)
            return;
        List<InputMethodInfo> list = ForkFeatures.listInputMethods(act);
        PackageManager pm = act.getPackageManager();
        List<ModernAppPickerDialog.Item> items = new ArrayList<>(list.size());
        for(InputMethodInfo info : list) {
            items.add(new ModernAppPickerDialog.Item(
                    info.getId(),
                    info.loadLabel(pm).toString(),
                    info.getPackageName(),
                    info.getPackageName(),
                    false));
        }
        String current = U.getPrefNew(act).getString(ForkFeatures.KEY_IME_TARGET, null);
        ModernAppPickerDialog.showSingle(act, getString(R.string.fork_ime_select_title),
                items, current, selected -> {
                    U.getPrefNew(act).edit()
                            .putString(ForkFeatures.KEY_IME_TARGET, selected.id).apply();
                    refreshAllValues();
                });
    }

    private void showLauncherSelectDialog() {
        Activity act = getActivity();
        if(act == null)
            return;
        List<ResolveInfo> list = ForkFeatures.listLaunchers(act);
        PackageManager pm = act.getPackageManager();
        List<ModernAppPickerDialog.Item> items = new ArrayList<>(list.size());
        for(ResolveInfo info : list) {
            String component = new ComponentName(
                    info.activityInfo.packageName, info.activityInfo.name).flattenToString();
            items.add(new ModernAppPickerDialog.Item(
                    component,
                    info.loadLabel(pm).toString(),
                    info.activityInfo.packageName,
                    info.activityInfo.packageName,
                    false));
        }
        String current = U.getPrefNew(act).getString(ForkFeatures.KEY_LAUNCHER_TARGET, null);
        ModernAppPickerDialog.showSingle(act, getString(R.string.fork_launcher_select_title),
                items, current, selected -> {
                    U.getPrefNew(act).edit()
                            .putString(ForkFeatures.KEY_LAUNCHER_TARGET, selected.id).apply();
                    refreshAllValues();
                });
    }

    private void showDisplayProfileDialog() {
        Activity act = getActivity();
        if(act == null)
            return;
        SharedPreferences prefMain = U.getPrefMain(act);
        String displayKey = prefMain.getString(ForkFeatures.KEY_LAST_DISPLAY_KEY, null);
        if(displayKey == null) {
            U.showToast(act, R.string.fork_display_profile_none);
            return;
        }
        String[][] profiles = U.listProfiles(act);
        if(profiles == null || profiles[0].length == 0) {
            U.showToast(act, R.string.no_profiles_found);
            return;
        }
        String current = prefMain.getString(ForkFeatures.KEY_DISPLAY_PROFILE_PREFIX + displayKey, "");
        LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);
        final Dialog[] holder = new Dialog[1];

        for(int i = 0; i <= profiles[1].length; i++) {
            final int idx = i;
            String label = (i == 0) ? getString(R.string.fork_none) : profiles[1][i - 1];
            String val = (i == 0) ? "" : profiles[0][i - 1];
            boolean sel = val.equals(current);

            LinearLayout item = new LinearLayout(act);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(UiStyle.dp(act, 14), UiStyle.dp(act, 12),
                    UiStyle.dp(act, 14), UiStyle.dp(act, 12));
            item.setBackground(UiStyle.rippleBg(act,
                    sel ? pal.primaryContainer : pal.cardAlt, 16f,
                    sel ? UiStyle.alpha(pal.primary, 120) : 0,
                    UiStyle.alpha(pal.primary, 36)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = UiStyle.dp(act, 8);

            TextView tv = new TextView(act);
            tv.setText(label);
            tv.setTextSize(15f);
            tv.setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            tv.setTextColor(sel ? pal.onPrimaryContainer : pal.text);
            item.addView(tv, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            item.setOnClickListener(v -> {
                SharedPreferences.Editor editor = U.getPrefMain(act).edit();
                if(idx == 0)
                    editor.remove(ForkFeatures.KEY_DISPLAY_PROFILE_PREFIX + displayKey);
                else
                    editor.putString(ForkFeatures.KEY_DISPLAY_PROFILE_PREFIX + displayKey,
                            profiles[0][idx - 1]);
                editor.apply();
                if(holder[0] != null)
                    holder[0].dismiss();
            });
            UiStyle.attachPressScale(item);
            list.addView(item, lp);
        }
        ScrollView sv = new ScrollView(act);
        sv.addView(list);
        holder[0] = createSheetDialog(act,
                prefMain.getString(ForkFeatures.KEY_LAST_DISPLAY_NAME, displayKey),
                sv, null, null, null, null);
    }

    private void showAutolaunchSelectDialog() {
        Activity act = getActivity();
        if(act == null)
            return;
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        PackageManager pm = act.getPackageManager();
        List<ResolveInfo> list = pm.queryIntentActivities(intent, 0);
        Collections.sort(list, (a, b) -> a.loadLabel(pm).toString()
                .compareToIgnoreCase(b.loadLabel(pm).toString()));

        List<ModernAppPickerDialog.Item> items = new ArrayList<>();
        items.add(new ModernAppPickerDialog.Item("", getString(R.string.fork_none), "", null, true));
        List<String> seen = new ArrayList<>();
        for(ResolveInfo info : list) {
            String pkg = info.activityInfo.packageName;
            if(seen.contains(pkg)) continue;
            seen.add(pkg);
            items.add(new ModernAppPickerDialog.Item(
                    pkg, info.loadLabel(pm).toString(), pkg, pkg, false));
        }
        String current = U.getPrefNew(act).getString(ForkFeatures.KEY_AUTOLAUNCH_PKG, "");
        ModernAppPickerDialog.showSingle(act, getString(R.string.fork_autolaunch_title),
                items, current, selected -> {
                    U.getPrefNew(act).edit()
                            .putString(ForkFeatures.KEY_AUTOLAUNCH_PKG, selected.id).apply();
                    refreshAllValues();
                });
    }

    private void showTvAppsSelectDialog() {
        Activity act = getActivity();
        if(act == null)
            return;
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.addCategory(Intent.CATEGORY_LAUNCHER);
        PackageManager pm = act.getPackageManager();
        List<ResolveInfo> resolved = pm.queryIntentActivities(intent, 0);
        Collections.sort(resolved, (a, b) -> a.loadLabel(pm).toString()
                .compareToIgnoreCase(b.loadLabel(pm).toString()));

        String self = act.getPackageName();
        List<String> pkgs = new ArrayList<>();
        List<ModernAppPickerDialog.Item> items = new ArrayList<>();
        for(ResolveInfo info : resolved) {
            String pkg = info.activityInfo.packageName;
            if(pkg.equals(self) || pkgs.contains(pkg)) continue;
            pkgs.add(pkg);
            items.add(new ModernAppPickerDialog.Item(
                    pkg, info.loadLabel(pm).toString(), pkg, pkg, false));
        }
        final List<String> selected = ForkFeatures.getTvApps(U.getPrefNew(act));
        // Keep selections whose app is no longer listed (e.g. uninstalled).
        final List<String> keep = new ArrayList<>();
        for(String pkg : selected) {
            if(!pkgs.contains(pkg))
                keep.add(pkg);
        }

        ModernAppPickerDialog.showMulti(act, getString(R.string.fork_tv_apps_title),
                items, selected, chosen -> {
                    StringBuilder sb = new StringBuilder();
                    for(String pkg : keep) {
                        if(sb.length() > 0) sb.append(',');
                        sb.append(pkg);
                    }
                    for(String pkg : chosen) {
                        if(sb.length() > 0) sb.append(',');
                        sb.append(pkg);
                    }
                    U.getPrefNew(act).edit()
                            .putString(ForkFeatures.KEY_TV_APPS, sb.toString()).apply();
                    refreshAllValues();
                });
    }

    private void showUsbDongleVidPidDialog() {
        Activity act = getActivity();
        if(act == null)
            return;
        LinearLayout body = new LinearLayout(act);
        body.setOrientation(LinearLayout.VERTICAL);

        TextView hintTv = new TextView(act);
        hintTv.setText(R.string.fork_usb_dongle_id_hint);
        hintTv.setTextSize(13f);
        hintTv.setTextColor(pal.textSub);
        hintTv.setPadding(0, 0, 0, UiStyle.dp(act, 10));
        body.addView(hintTv);

        final EditText input = new EditText(act);
        input.setSingleLine(true);
        input.setHint(ForkFeatures.DEFAULT_USB_DONGLE_VID_PID);
        input.setText(ForkFeatures.getUsbDongleVidPid(U.getPrefMain(act)));
        input.setTextColor(pal.text);
        input.setHintTextColor(pal.textSub);
        input.setBackground(UiStyle.roundBg(act, pal.cardAlt, 16f, UiStyle.alpha(pal.outline, 90)));
        input.setPadding(UiStyle.dp(act, 14), UiStyle.dp(act, 12),
                UiStyle.dp(act, 14), UiStyle.dp(act, 12));
        body.addView(input);

        final Dialog[] holder = new Dialog[1];
        holder[0] = createSheetDialog(act, getString(R.string.fork_usb_dongle_id_title), body,
                getString(R.string.fork_usb_dongle_id_reset), () -> {
                    U.getPrefMain(act).edit()
                            .putString(ForkFeatures.KEY_USB_DONGLE_VID_PID, ForkFeatures.DEFAULT_USB_DONGLE_VID_PID).apply();
                    U.getPrefNew(act).edit()
                            .putString(ForkFeatures.KEY_USB_DONGLE_VID_PID, ForkFeatures.DEFAULT_USB_DONGLE_VID_PID).apply();
                    refreshAllValues();
                    ForkFeatures.syncUsbDongleAsync(act, true);
                },
                getString(android.R.string.ok), () -> {
                    String raw = input.getText().toString().trim();
                    if(!ForkFeatures.isValidUsbDongleVidPid(raw)) {
                        U.showToast(act, R.string.fork_usb_dongle_id_invalid);
                        return;
                    }
                    String normalized = ForkFeatures.normalizeUsbDongleVidPid(raw);
                    U.getPrefMain(act).edit()
                            .putString(ForkFeatures.KEY_USB_DONGLE_VID_PID, normalized).apply();
                    U.getPrefNew(act).edit()
                            .putString(ForkFeatures.KEY_USB_DONGLE_VID_PID, normalized).apply();
                    refreshAllValues();
                    ForkFeatures.syncUsbDongleAsync(act, true);
                    if(holder[0] != null)
                        holder[0].dismiss();
                });
    }

    private void requestShizukuIfNeeded() {
        if(ForkFeatures.shizukuAvailable() && !ForkFeatures.shizukuGranted()) {
            try {
                Shizuku.addRequestPermissionResultListener(this);
                Shizuku.requestPermission(1001);
            } catch (Throwable ignored) {}
        }
    }

    @Override
    public void onRequestPermissionResult(int requestCode, int grantResult) {
        try {
            Shizuku.removeRequestPermissionResultListener(this);
        } catch (Throwable ignored) {}
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if(item.getItemId() == android.R.id.home) {
            onBackPressed();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    public void onBackPressed() {
        saveSettings();
        if(getActivity() != null)
            getActivity().finish();
    }

    private void saveSettings() {
        Activity act = getActivity();
        if(act == null)
            return;
        saveSettings = false;
        initializedPrefs = false;

        SharedPreferences prefNew = U.getPrefNew(act);
        SharedPreferences prefMain = U.getPrefMain(act);

        if(safeMode) {
            safeMode = false;
            Intent serviceIntent = new Intent(act, SafeModeToggleService.class);
            if(prefNew.getBoolean("safe_mode", false) && !prefMain.getBoolean("safe_mode", false)) {
                serviceIntent.putExtra("safe_mode", true);
                U.startService(act, serviceIntent);
            } else if(!prefNew.getBoolean("safe_mode", false) && prefMain.getBoolean("safe_mode", false)) {
                serviceIntent.putExtra("safe_mode", false);
                U.startService(act, serviceIntent);
            }
        }

        Intent serviceIntent = new Intent(act, DisplayConnectionService.class);
        if(prefNew.getBoolean("hdmi", true))
            U.startService(act, serviceIntent);
        else
            act.stopService(serviceIntent);

        SharedPreferences.Editor editor = prefMain.edit();
        editor.putBoolean("safe_mode", prefNew.getBoolean("safe_mode", false));
        editor.putBoolean("hdmi", prefNew.getBoolean("hdmi", true));
        editor.putBoolean("expert_mode", prefNew.getBoolean("expert_mode", false));
        editor.putBoolean("force_backlight_off", prefNew.getBoolean("force_backlight_off", false));
        editor.putBoolean("tasker_enabled", prefNew.getBoolean("tasker_enabled", true));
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

    public void onExpertModeDialogPositiveClick(CheckBoxPreference checkBoxPreference) {
        try {
            if(checkBoxPreference != null)
                checkBoxPreference.setChecked(true);
            if(getActivity() != null)
                U.getPrefNew(getActivity()).edit().putBoolean("expert_mode", true).apply();
            PrefRow pr = rowMap.get("expert_mode");
            if(pr != null && pr.toggle != null)
                pr.toggle.setChecked(true);
            refreshDependencies();
        } catch (NullPointerException ignored) {}
    }

    public void onSafeModeDialogPositiveClick(CheckBoxPreference checkBoxPreference) {
        try {
            if(checkBoxPreference != null)
                checkBoxPreference.setChecked(false);
            if(getActivity() != null)
                U.getPrefNew(getActivity()).edit().putBoolean("safe_mode", false).apply();
            PrefRow pr = rowMap.get("safe_mode");
            if(pr != null && pr.toggle != null)
                pr.toggle.setChecked(false);
            safeModePrefChanged();
        } catch (NullPointerException ignored) {}
    }

    private void safeModePrefChanged() {
        if(getActivity() == null)
            return;
        SharedPreferences prefCurrent = U.getPrefCurrent(getActivity());
        if(!prefCurrent.getBoolean("not_active", true) && !"quick_actions".equals(prefCurrent.getString("filename", "0")))
            safeMode = true;
    }
}
