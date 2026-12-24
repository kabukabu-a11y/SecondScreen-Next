/* Copyright 2026 kabukabu (fork additions)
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
import android.app.Dialog;
import android.content.Context;
import android.hardware.display.DisplayManager;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.farmerbb.secondscreen.R;
import com.farmerbb.secondscreen.service.DisplayConnectionService;
import com.farmerbb.secondscreen.util.ForkFeatures;
import com.farmerbb.secondscreen.util.U;

// Modern OriginOS-MEMC inspired Quick Actions bottom sheet:
// - 28dp rounded modal sheet with drag handle, status pill, and smooth enter animation
// - Icon-prefixed 18dp rounded action cards + press-scale + ripple
// - Nested rounded option picker sheet (zero legacy AlertDialog / ListPreference UI)
public final class ModernQuickActionsDialog {

    private ModernQuickActionsDialog() {}

    public static void show(Activity act, Runnable onActionComplete, Runnable onDismiss) {
        if (act == null || act.isFinishing())
            return;

        final UiStyle.Palette pal = UiStyle.palette(act);
        final SharedPreferences prefMain = U.getPrefMain(act);
        final SharedPreferences prefCurrent = U.getPrefCurrent(act);
        final SharedPreferences prefSaved = U.getPrefQuickActions(act);

        // Snapshot current active profile into quick_actions.xml just like the legacy flow.
        QuickActionsEngine.loadCurrentProfile(act, prefSaved, prefCurrent);

        final Dialog dialog = new Dialog(act);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (onDismiss != null) {
            dialog.setOnDismissListener(d -> onDismiss.run());
        }

        FrameLayout outer = new FrameLayout(act);
        outer.setClipChildren(false);

        LinearLayout sheet = new LinearLayout(act);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(UiStyle.roundBg(act, pal.card, 28f, UiStyle.alpha(pal.outline, 100)));
        sheet.setPadding(UiStyle.dp(act, 18), UiStyle.dp(act, 12),
                UiStyle.dp(act, 18), UiStyle.dp(act, 16));
        sheet.setElevation(UiStyle.dp(act, 10));

        // Drag handle
        View handle = new View(act);
        handle.setBackground(UiStyle.roundBg(act, UiStyle.alpha(pal.outline, 155), 3f, 0));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                UiStyle.dp(act, 40), UiStyle.dp(act, 5));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = UiStyle.dp(act, 12);
        sheet.addView(handle, hlp);

        // Header row with icon badge + title
        LinearLayout headerRow = new LinearLayout(act);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        headerRow.setPadding(UiStyle.dp(act, 2), 0, UiStyle.dp(act, 2), UiStyle.dp(act, 6));

        FrameLayout titleIconBox = new FrameLayout(act);
        titleIconBox.setBackground(UiStyle.roundBg(act, pal.primaryContainer, 12f, 0));
        ImageView titleIcon = new ImageView(act);
        titleIcon.setImageResource(R.drawable.ic_bolt_modern);
        titleIcon.setImageTintList(ColorStateList.valueOf(pal.onPrimaryContainer));
        FrameLayout.LayoutParams tiLp = new FrameLayout.LayoutParams(
                UiStyle.dp(act, 20), UiStyle.dp(act, 20), Gravity.CENTER);
        titleIconBox.addView(titleIcon, tiLp);
        LinearLayout.LayoutParams tibLp = new LinearLayout.LayoutParams(
                UiStyle.dp(act, 36), UiStyle.dp(act, 36));
        tibLp.setMarginEnd(UiStyle.dp(act, 12));
        headerRow.addView(titleIconBox, tibLp);

        final boolean tvUi = UiStyle.isTvUi(act);
        LinearLayout titleCol = new LinearLayout(act);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView titleTv = new TextView(act);
        titleTv.setText(R.string.label_quick_actions);
        titleTv.setTextSize(tvUi ? 21f : 19f);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleTv.setTextColor(pal.text);
        titleCol.addView(titleTv);

        TextView subTv = new TextView(act);
        subTv.setText(R.string.ui_quick_actions_subtitle);
        subTv.setTextSize(tvUi ? 14f : 12f);
        subTv.setTextColor(pal.textSub);
        titleCol.addView(subTv);
        headerRow.addView(titleCol, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sheet.addView(headerRow);

        ScrollView scroll = new ScrollView(act);
        scroll.setVerticalScrollBarEnabled(false);
        DisplayMetrics dm = act.getResources().getDisplayMetrics();
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scrollLp.topMargin = UiStyle.dp(act, 10);
        // Constrain height so the sheet comfortably scrolls on compact phones.
        final int maxListHeight = (int) (dm.heightPixels * (tvUi ? 0.64f : 0.56f));

        LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);

        boolean canReset = prefSaved.getBoolean("quick_actions_active", false)
                || !prefCurrent.getBoolean("not_active", true);
        if (canReset) {
            list.addView(buildActionRow(act, pal, R.drawable.ic_reset_modern,
                    act.getString(R.string.quick_turn_off),
                    act.getString(R.string.quick_turn_off_description),
                    true, false, () -> {
                        QuickActionsEngine.runResetSettings(act);
                        if (onActionComplete != null) onActionComplete.run();
                        dialog.dismiss();
                    }));
        }

        if (ForkFeatures.blackModeSupported() || ForkFeatures.blackModeNeedsRestore(act)) {
            // kabu.25: same guard as the main-screen button — no turning
            // the panel black with no external display connected, and
            // explain how to restore it before turning it on.
            boolean blackNeedsRestore = ForkFeatures.blackModeNeedsRestore(act);
            DisplayManager displayManager = (DisplayManager) act.getSystemService(Context.DISPLAY_SERVICE);
            boolean connected = DisplayConnectionService.countExternalDisplays(displayManager) > 0;
            boolean canToggle = connected || blackNeedsRestore;
            LinearLayout blackRow = buildActionRow(act, pal, R.drawable.ic_lock_modern,
                    act.getString(blackNeedsRestore
                            ? R.string.ui_quick_black_off : R.string.ui_quick_black_on),
                    act.getString(!canToggle ? R.string.ui_quick_black_needs_display
                            : blackNeedsRestore ? R.string.ui_status_black_on
                            : R.string.ui_quick_black_summary),
                    blackNeedsRestore, false, () -> {
                        if (blackNeedsRestore) {
                            ForkFeatures.toggleBlackModeAsync(act);
                            if (onActionComplete != null) onActionComplete.run();
                            dialog.dismiss();
                        } else {
                            new androidx.appcompat.app.AlertDialog.Builder(act)
                                    .setTitle(R.string.ui_black_confirm_title)
                                    .setMessage(R.string.ui_black_confirm_message)
                                    .setPositiveButton(R.string.ui_black_confirm_positive, (d, w) -> {
                                        ForkFeatures.toggleBlackModeAsync(act);
                                        if (onActionComplete != null) onActionComplete.run();
                                        dialog.dismiss();
                                    })
                                    .setNegativeButton(android.R.string.cancel, null)
                                    .show();
                        }
                    });
            blackRow.setEnabled(canToggle);
            blackRow.setFocusable(canToggle);
            blackRow.setAlpha(canToggle ? 1f : 0.55f);
            list.addView(blackRow);
        }

        // Lock device action
        String[] notifActions = act.getResources().getStringArray(R.array.pref_notification_action_list);
        String lockTitle = notifActions.length > 2 ? notifActions[2] : act.getString(R.string.ui_quick_lock_summary);
        list.addView(buildActionRow(act, pal, R.drawable.ic_lock_modern,
                lockTitle,
                act.getString(R.string.ui_quick_lock_summary),
                false, false, () -> {
                    QuickActionsEngine.lockDevice(act);
                    if (onActionComplete != null) onActionComplete.run();
                    dialog.dismiss();
                }));

        boolean landscape = prefMain.getBoolean("landscape", false);
        boolean nonRoot = U.isInNonRootMode(act);

        // Resolution
        addChoiceAction(act, pal, list, dialog, onActionComplete,
                R.drawable.ic_aspect_ratio_modern,
                act.getString(R.string.pref_title_resolution),
                "temp_size",
                R.array.pref_resolution_list,
                landscape ? R.array.pref_resolution_list_values_landscape : R.array.pref_resolution_list_values,
                prefSaved.getString("size", "reset"));

        // Density (DPI)
        addChoiceAction(act, pal, list, dialog, onActionComplete,
                R.drawable.ic_display_modern,
                act.getString(R.string.pref_title_dpi),
                "temp_density",
                R.array.pref_dpi_list,
                R.array.pref_dpi_list_values,
                prefSaved.getString("density", "reset"));

        // Screen orientation
        addChoiceAction(act, pal, list, dialog, onActionComplete,
                R.drawable.ic_rotation_modern,
                act.getString(R.string.quick_rotation),
                "temp_rotation_lock_new",
                R.array.pref_rotation_list,
                R.array.pref_rotation_list_values,
                prefSaved.getString("rotation_lock_new", "do-nothing"));

        // Screen timeout
        addChoiceAction(act, pal, list, dialog, onActionComplete,
                R.drawable.ic_timer_modern,
                act.getString(R.string.quick_screen_timeout),
                "temp_screen_timeout",
                R.array.pref_screen_timeout_list,
                R.array.pref_screen_timeout_list_values,
                prefSaved.getString("screen_timeout", "do-nothing"));

        // Immersive mode
        if (U.canEnableImmersiveMode()) {
            addChoiceAction(act, pal, list, dialog, onActionComplete,
                    R.drawable.ic_fullscreen_modern,
                    act.getString(R.string.pref_title_immersive_alt),
                    "temp_immersive_new",
                    R.array.pref_immersive_list_alt,
                    R.array.pref_immersive_list_values_alt,
                    prefSaved.getString("immersive_new", "do-nothing"));
        }

        // Overscan
        if (U.canEnableOverscan()) {
            addChoiceAction(act, pal, list, dialog, onActionComplete,
                    R.drawable.ic_aspect_ratio_modern,
                    act.getString(R.string.quick_overscan),
                    "temp_overscan",
                    R.array.pref_quick_actions_overscan,
                    R.array.pref_quick_actions_overscan_values,
                    prefSaved.getBoolean("overscan", false) ? "20%" : "Off");
        }

        // Backlight
        addChoiceAction(act, pal, list, dialog, onActionComplete,
                R.drawable.ic_brightness_modern,
                act.getString(R.string.quick_backlight),
                "temp_backlight_off",
                R.array.pref_quick_actions,
                R.array.pref_quick_actions_values,
                prefSaved.getBoolean("backlight_off", false) ? "Off" : "On");

        // Vibration
        addChoiceAction(act, pal, list, dialog, onActionComplete,
                R.drawable.ic_vibration_modern,
                act.getString(R.string.quick_vibration),
                "temp_vibration_off",
                R.array.pref_quick_actions,
                R.array.pref_quick_actions_values,
                prefSaved.getBoolean("vibration_off", false) ? "Off" : "On");

        if (!nonRoot && U.getChromePackageName(act) != null) {
            addChoiceAction(act, pal, list, dialog, onActionComplete,
                    R.drawable.ic_code_modern,
                    act.getString(R.string.quick_chrome),
                    "temp_chrome",
                    R.array.pref_quick_actions,
                    R.array.pref_quick_actions_values,
                    prefSaved.getBoolean("chrome", false) ? "On" : "Off");
        }

        if (!nonRoot && U.canEnableFreeform(act)) {
            addChoiceAction(act, pal, list, dialog, onActionComplete,
                    R.drawable.ic_fullscreen_modern,
                    act.getString(R.string.quick_freeform),
                    "temp_freeform",
                    R.array.pref_quick_actions,
                    R.array.pref_quick_actions_values,
                    prefSaved.getBoolean("freeform", false) ? "On" : "Off");
        }

        if (!nonRoot) {
            addChoiceAction(act, pal, list, dialog, onActionComplete,
                    R.drawable.ic_rotation_modern,
                    act.getString(R.string.quick_hdmi_rotation),
                    "temp_hdmi_rotation",
                    R.array.pref_hdmi_rotation_list,
                    R.array.pref_hdmi_rotation_list_values,
                    prefSaved.getString("hdmi_rotation", "landscape"));
        }

        scroll.addView(list);
        scroll.post(() -> {
            if (scroll.getHeight() > maxListHeight) {
                ViewGroup.LayoutParams lp = scroll.getLayoutParams();
                lp.height = maxListHeight;
                scroll.setLayoutParams(lp);
            }
        });
        sheet.addView(scroll, scrollLp);

        // Close pill button
        Button closeBtn = new Button(act);
        closeBtn.setText(R.string.action_close);
        closeBtn.setAllCaps(false);
        closeBtn.setTextSize(tvUi ? 16f : 14f);
        closeBtn.setTypeface(Typeface.DEFAULT_BOLD);
        closeBtn.setStateListAnimator(null);
        closeBtn.setTextColor(pal.primary);
        closeBtn.setBackground(UiStyle.focusableCardBg(act, pal, pal.cardAlt, 18f,
                UiStyle.alpha(pal.outline, 100)));
        closeBtn.setMinHeight(UiStyle.dp(act, tvUi ? 52 : 46));
        closeBtn.setOnClickListener(v -> dialog.dismiss());
        UiStyle.attachPressScale(closeBtn);
        UiStyle.attachFocusScale(closeBtn);
        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cbLp.topMargin = UiStyle.dp(act, 12);
        sheet.addView(closeBtn, cbLp);

        outer.addView(sheet, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        dialog.setContentView(outer);
        styleSheetWindow(act, dialog);
        animateSheetEnter(sheet, dialog);
        if (tvUi) {
            list.post(() -> {
                for (int i = 0; i < list.getChildCount(); i++) {
                    View child = list.getChildAt(i);
                    if (child.isEnabled() && child.isFocusable()) {
                        child.requestFocus();
                        return;
                    }
                }
                closeBtn.requestFocus();
            });
        }
    }

    private static void addChoiceAction(Activity act, UiStyle.Palette pal, LinearLayout list,
                                        Dialog parentDialog, Runnable onActionComplete,
                                        int iconRes, String title, String key,
                                        int entriesRes, int valuesRes, String currentValue) {
        String[] entries = act.getResources().getStringArray(entriesRes);
        String[] values = act.getResources().getStringArray(valuesRes);
        String curLabel = act.getString(R.string.ui_quick_option_tap_to_select);
        for (int i = 0; i < entries.length && i < values.length; i++) {
            if (values[i].equals(currentValue)) {
                curLabel = entries[i];
                break;
            }
        }
        list.addView(buildActionRow(act, pal, iconRes, title, curLabel, false, true,
                () -> showChoiceSubSheet(act, pal, parentDialog, onActionComplete,
                        iconRes, title, key, entries, values, currentValue)));
    }

    private static void showChoiceSubSheet(Activity act, UiStyle.Palette pal,
                                           Dialog parentDialog, Runnable onActionComplete,
                                           int iconRes, String title, String key,
                                           String[] entries, String[] values, String currentValue) {
        final Dialog sub = new Dialog(act);
        sub.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout sheet = new LinearLayout(act);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setBackground(UiStyle.roundBg(act, pal.card, 28f, UiStyle.alpha(pal.outline, 100)));
        sheet.setPadding(UiStyle.dp(act, 18), UiStyle.dp(act, 12),
                UiStyle.dp(act, 18), UiStyle.dp(act, 16));

        View handle = new View(act);
        handle.setBackground(UiStyle.roundBg(act, UiStyle.alpha(pal.outline, 155), 3f, 0));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                UiStyle.dp(act, 40), UiStyle.dp(act, 5));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = UiStyle.dp(act, 12);
        sheet.addView(handle, hlp);

        LinearLayout head = new LinearLayout(act);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(UiStyle.dp(act, 2), 0, UiStyle.dp(act, 2), UiStyle.dp(act, 12));

        ImageView iv = new ImageView(act);
        iv.setImageResource(iconRes);
        iv.setImageTintList(ColorStateList.valueOf(pal.primary));
        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(
                UiStyle.dp(act, 22), UiStyle.dp(act, 22));
        ivLp.setMarginEnd(UiStyle.dp(act, 10));
        head.addView(iv, ivLp);

        boolean tvUi = UiStyle.isTvUi(act);
        TextView tv = new TextView(act);
        tv.setText(title);
        tv.setTextSize(tvUi ? 20.5f : 18f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(pal.text);
        head.addView(tv, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        sheet.addView(head);

        ScrollView sv = new ScrollView(act);
        sv.setVerticalScrollBarEnabled(false);
        LinearLayout options = new LinearLayout(act);
        options.setOrientation(LinearLayout.VERTICAL);
        View initialFocus = null;

        for (int i = 0; i < entries.length && i < values.length; i++) {
            final String val = values[i];
            boolean sel = val.equals(currentValue);

            LinearLayout item = new LinearLayout(act);
            item.setOrientation(LinearLayout.HORIZONTAL);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setFocusable(true);
            item.setFocusableInTouchMode(false);
            int hp = UiStyle.dp(act, tvUi ? 18 : 14);
            int vp = UiStyle.dp(act, tvUi ? 15 : 12);
            item.setPadding(hp, vp, hp, vp);
            item.setBackground(UiStyle.focusableCardBg(act, pal,
                    sel ? pal.primaryContainer : pal.cardAlt, 16f,
                    sel ? UiStyle.alpha(pal.primary, 120) : 0));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = UiStyle.dp(act, 8);

            TextView label = new TextView(act);
            label.setText(entries[i]);
            label.setTextSize(tvUi ? 17.5f : 15f);
            label.setTypeface(sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            label.setTextColor(sel ? pal.onPrimaryContainer : pal.text);
            item.addView(label, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (sel) {
                ImageView check = new ImageView(act);
                check.setImageResource(R.drawable.ic_check_circle_modern);
                check.setImageTintList(ColorStateList.valueOf(pal.primary));
                item.addView(check, new LinearLayout.LayoutParams(
                        UiStyle.dp(act, 20), UiStyle.dp(act, 20)));
            }

            item.setOnClickListener(v -> {
                QuickActionsEngine.runQuickAction(act, key, val, false);
                if (onActionComplete != null) onActionComplete.run();
                sub.dismiss();
                if (parentDialog != null && parentDialog.isShowing())
                    parentDialog.dismiss();
            });
            UiStyle.attachPressScale(item);
            UiStyle.attachFocusScale(item);
            options.addView(item, lp);
            if (sel || initialFocus == null)
                initialFocus = item;
        }

        sv.addView(options);
        DisplayMetrics dm = act.getResources().getDisplayMetrics();
        final int maxSubHeight = (int) (dm.heightPixels * (tvUi ? 0.60f : 0.52f));
        sv.post(() -> {
            if (sv.getHeight() > maxSubHeight) {
                ViewGroup.LayoutParams lp = sv.getLayoutParams();
                lp.height = maxSubHeight;
                sv.setLayoutParams(lp);
            }
        });
        sheet.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button cancelBtn = new Button(act);
        cancelBtn.setText(R.string.action_cancel);
        cancelBtn.setAllCaps(false);
        cancelBtn.setTextSize(tvUi ? 16f : 14f);
        cancelBtn.setTypeface(Typeface.DEFAULT_BOLD);
        cancelBtn.setStateListAnimator(null);
        cancelBtn.setTextColor(pal.primary);
        cancelBtn.setBackground(UiStyle.focusableCardBg(act, pal, pal.cardAlt, 18f,
                UiStyle.alpha(pal.outline, 100)));
        cancelBtn.setMinHeight(UiStyle.dp(act, tvUi ? 50 : 44));
        cancelBtn.setOnClickListener(v -> sub.dismiss());
        UiStyle.attachPressScale(cancelBtn);
        UiStyle.attachFocusScale(cancelBtn);
        LinearLayout.LayoutParams cbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cbLp.topMargin = UiStyle.dp(act, 10);
        sheet.addView(cancelBtn, cbLp);

        sub.setContentView(sheet);
        styleSheetWindow(act, sub);
        animateSheetEnter(sheet, sub);
        if (tvUi && initialFocus != null) {
            final View focusTarget = initialFocus;
            focusTarget.post(focusTarget::requestFocus);
        }
    }

    private static LinearLayout buildActionRow(Activity act, UiStyle.Palette pal, int iconRes,
                                               String title, String summary, boolean highlight,
                                               boolean showChevron, Runnable onClick) {
        boolean tvUi = UiStyle.isTvUi(act);
        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setFocusable(true);
        row.setFocusableInTouchMode(false);
        int hp = UiStyle.dp(act, tvUi ? 18 : 14);
        int vp = UiStyle.dp(act, tvUi ? 15 : 12);
        row.setPadding(hp, vp, hp, vp);
        int bgColor = highlight ? pal.primaryContainer : pal.cardAlt;
        int stroke = highlight ? UiStyle.alpha(pal.primary, 130) : UiStyle.alpha(pal.outline, 55);
        row.setBackground(UiStyle.focusableCardBg(act, pal, bgColor, 18f, stroke));

        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = UiStyle.dp(act, tvUi ? 10 : 8);
        row.setLayoutParams(rlp);

        FrameLayout iconBox = new FrameLayout(act);
        iconBox.setBackground(UiStyle.roundBg(act,
                highlight ? pal.primary : pal.card, 12f, 0));
        ImageView icon = new ImageView(act);
        icon.setImageResource(iconRes);
        icon.setImageTintList(ColorStateList.valueOf(highlight ? pal.onPrimary : pal.primary));
        int iconDp = tvUi ? 22 : 19;
        iconBox.addView(icon, new FrameLayout.LayoutParams(
                UiStyle.dp(act, iconDp), UiStyle.dp(act, iconDp), Gravity.CENTER));
        int boxDp = tvUi ? 44 : 38;
        LinearLayout.LayoutParams ibLp = new LinearLayout.LayoutParams(
                UiStyle.dp(act, boxDp), UiStyle.dp(act, boxDp));
        ibLp.setMarginEnd(UiStyle.dp(act, 12));
        row.addView(iconBox, ibLp);

        LinearLayout textCol = new LinearLayout(act);
        textCol.setOrientation(LinearLayout.VERTICAL);

        TextView titleTv = new TextView(act);
        titleTv.setText(title);
        titleTv.setTextSize(tvUi ? 17.5f : 15f);
        titleTv.setTypeface(Typeface.DEFAULT_BOLD);
        titleTv.setTextColor(highlight ? pal.onPrimaryContainer : pal.text);
        titleTv.setMaxLines(1);
        titleTv.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(titleTv);

        if (summary != null && !summary.isEmpty()) {
            TextView sumTv = new TextView(act);
            sumTv.setText(summary);
            sumTv.setTextSize(tvUi ? 14f : 12f);
            sumTv.setTextColor(highlight ? pal.onPrimaryContainer : pal.textSub);
            sumTv.setMaxLines(2);
            sumTv.setEllipsize(TextUtils.TruncateAt.END);
            textCol.addView(sumTv);
        }

        row.addView(textCol, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (showChevron) {
            ImageView chev = new ImageView(act);
            chev.setImageResource(R.drawable.ic_chevron_right_modern);
            chev.setImageTintList(ColorStateList.valueOf(pal.textSub));
            LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(
                    UiStyle.dp(act, 18), UiStyle.dp(act, 18));
            cLp.setMarginStart(UiStyle.dp(act, 8));
            row.addView(chev, cLp);
        }

        row.setOnClickListener(v -> onClick.run());
        UiStyle.attachPressScale(row);
        UiStyle.attachFocusScale(row);
        return row;
    }

    private static void styleSheetWindow(Activity act, Dialog dialog) {
        Window w = dialog.getWindow();
        if (w == null)
            return;
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        DisplayMetrics dm = act.getResources().getDisplayMetrics();
        WindowManager.LayoutParams lp = w.getAttributes();
        boolean tvUi = UiStyle.isTvUi(act);
        lp.width = tvUi
                ? Math.min(UiStyle.dp(act, 640), (int) (dm.widthPixels * 0.86f))
                : (UiStyle.isLargeScreen(act)
                    ? Math.min(UiStyle.dp(act, 560), (int) (dm.widthPixels * 0.85f))
                    : (int) (dm.widthPixels * 0.94f));
        lp.gravity = (tvUi ? Gravity.CENTER : Gravity.BOTTOM) | Gravity.CENTER_HORIZONTAL;
        lp.y = tvUi ? 0 : UiStyle.dp(act, 16);
        w.setAttributes(lp);
    }

    private static void animateSheetEnter(View sheet, Dialog dialog) {
        sheet.setAlpha(0f);
        sheet.setTranslationY(UiStyle.dp(sheet.getContext(), 28));
        dialog.show();
        sheet.animate().alpha(1f).translationY(0f).setDuration(220).start();
    }
}
