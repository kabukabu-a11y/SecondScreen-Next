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
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.StateListDrawable;
import android.preference.EditTextPreference;
import android.preference.CheckBoxPreference;
import android.preference.ListPreference;
import android.preference.PreferenceCategory;
import android.preference.PreferenceGroup;
import android.preference.PreferenceScreen;
import android.preference.Preference;
import android.text.InputType;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.farmerbb.secondscreen.R;

// kabu.30: modern replacement for the remaining legacy AlertDialog /
// ListPreference / EditTextPreference / Spinner dialogs (profile edit,
// new profile, expert resolution, HDMI rotation, ...). Same visual
// language as ModernQuickActionsDialog: 28dp rounded bottom sheet with
// drag handle, icon badge header, 16-18dp rounded option rows with a
// check on the selected value, and pill buttons (filled primary +
// cardAlt secondary), all from the UiStyle Dynamic Color palette.
// On TV / external displays the sheet is centered and enlarged.
public final class ModernDialogs {

    private ModernDialogs() {}

    public interface ChoiceCallback {
        void onChoice(int index, String value);
    }

    public interface TextCallback {
        void onText(String text);
    }

    public interface TwoTextCallback {
        void onText(String first, String second);
    }

    public interface NewProfileCallback {
        void onCreate(String name, int pos);
    }

    public interface CheckboxCallback {
        void onPositive(boolean checked);
    }

    private static final int TAG_POSITIVE = 0x4d444c47; // "MDLG"

    // ------------------------------------------------------------------
    // Public builders. Each returns a Dialog ready to show(); the caller
    // (or DialogFragment) owns showing/dismissing. Buttons dismiss first,
    // then run their callback, matching AlertDialog semantics.
    // ------------------------------------------------------------------

    public static Dialog message(Activity act, int iconRes, CharSequence title,
                                 CharSequence message, CharSequence positiveText,
                                 Runnable onPositive, CharSequence negativeText,
                                 Runnable onNegative) {
        return message(act, iconRes, title, message, positiveText, onPositive,
                negativeText, onNegative, false);
    }

    public static Dialog message(Activity act, int iconRes, CharSequence title,
                                 CharSequence message, CharSequence positiveText,
                                 Runnable onPositive, CharSequence negativeText,
                                 Runnable onNegative, boolean dangerPositive) {
        Sheet sheet = new Sheet(act, iconRes, title, null);
        if (message != null && message.length() > 0)
            sheet.addMessage(message);
        sheet.addButtons(positiveText, onPositive, negativeText, onNegative, dangerPositive);
        return sheet.build();
    }

    public static Dialog messageWithCheckbox(Activity act, int iconRes, CharSequence title,
                                             CharSequence message, CharSequence checkboxText,
                                             boolean initiallyChecked,
                                             CharSequence positiveText, CheckboxCallback onPositive,
                                             CharSequence negativeText, Runnable onNegative) {
        Sheet sheet = new Sheet(act, iconRes, title, null);
        if (message != null && message.length() > 0)
            sheet.addMessage(message);
        CheckBox checkBox = sheet.addCheckbox(checkboxText, initiallyChecked);
        sheet.addButtons(positiveText,
                () -> { if (onPositive != null) onPositive.onPositive(checkBox.isChecked()); },
                negativeText, onNegative, false);
        return sheet.build();
    }

    public static Dialog choice(Activity act, int iconRes, CharSequence title,
                                CharSequence[] entries, String[] values, String currentValue,
                                ChoiceCallback callback) {
        Sheet sheet = new Sheet(act, iconRes, title, null);
        LinearLayout options = new LinearLayout(act);
        options.setOrientation(LinearLayout.VERTICAL);
        View initialFocus = null;
        for (int i = 0; i < entries.length; i++) {
            final int index = i;
            final String value = values != null && i < values.length ? values[i] : null;
            boolean selected = value != null && value.equals(currentValue);
            LinearLayout row = sheet.optionRow(entries[i], selected);
            row.setOnClickListener(v -> {
                sheet.dialog.dismiss();
                if (callback != null) callback.onChoice(index, value);
            });
            options.addView(row);
            if (selected || initialFocus == null)
                initialFocus = row;
        }
        sheet.addScrollable(options);
        sheet.addButtons(null, null, act.getString(R.string.action_cancel), null, false);
        sheet.initialFocus = initialFocus;
        return sheet.build();
    }

    public static Dialog textInput(Activity act, int iconRes, CharSequence title,
                                   String initialText, CharSequence hint, int inputType,
                                   boolean selectAll, TextCallback callback) {
        Sheet sheet = new Sheet(act, iconRes, title, null);
        EditText field = sheet.addField(hint, inputType);
        field.setText(initialText != null ? initialText : "");
        if (selectAll)
            field.selectAll();
        else
            field.setSelection(field.getText().length());
        sheet.addButtons(act.getString(R.string.action_ok),
                () -> { if (callback != null) callback.onText(field.getText().toString()); },
                act.getString(R.string.action_cancel), null, false);
        sheet.focusField = field;
        return sheet.build();
    }

    // Expert-mode resolution: two numeric fields with a "x" separator and
    // preset chips. Field order is exactly as the caller passes it
    // (legacy "height" argument first), so saved values are unchanged.
    public static Dialog resolution(Activity act, String first, String second,
                                    TwoTextCallback callback) {
        Sheet sheet = new Sheet(act, R.drawable.ic_aspect_ratio_modern,
                act.getString(R.string.pref_title_resolution), null);

        LinearLayout row = new LinearLayout(act);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        EditText firstField = sheet.newField(null, InputType.TYPE_CLASS_NUMBER);
        firstField.setText(first != null ? first : "");
        firstField.setGravity(Gravity.CENTER);
        firstField.setTextSize(sheet.tvUi ? 20f : 18f);
        firstField.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(firstField, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView x = new TextView(act);
        x.setText(R.string.x);
        x.setTextSize(18f);
        x.setTypeface(Typeface.DEFAULT_BOLD);
        x.setTextColor(sheet.pal.textSub);
        x.setPadding(UiStyle.dp(act, 10), 0, UiStyle.dp(act, 10), 0);
        row.addView(x);

        EditText secondField = sheet.newField(null, InputType.TYPE_CLASS_NUMBER);
        secondField.setText(second != null ? second : "");
        secondField.setGravity(Gravity.CENTER);
        secondField.setTextSize(sheet.tvUi ? 20f : 18f);
        secondField.setTypeface(Typeface.DEFAULT_BOLD);
        row.addView(secondField, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = UiStyle.dp(act, 6);
        sheet.body.addView(row, rowLp);

        // Preset chips, oriented to match the current field order.
        boolean landscapeOrder = parseInt(first) >= parseInt(second);
        int[][] presets = {{3840, 2160}, {2560, 1440}, {1920, 1080}, {1280, 720}};
        LinearLayout chips = new LinearLayout(act);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        for (int[] preset : presets) {
            int a = landscapeOrder ? preset[0] : preset[1];
            int b = landscapeOrder ? preset[1] : preset[0];
            String label = preset[0] == 3840 ? "4K"
                    : preset[0] == 2560 ? "1440p"
                    : preset[0] == 1920 ? "1080p" : "720p";
            Button chip = sheet.chip(label);
            chip.setOnClickListener(v -> {
                firstField.setText(String.valueOf(a));
                secondField.setText(String.valueOf(b));
                firstField.setSelection(firstField.getText().length());
            });
            LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (chips.getChildCount() > 0)
                chipLp.setMarginStart(UiStyle.dp(act, 8));
            chips.addView(chip, chipLp);
        }
        LinearLayout.LayoutParams chipsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chipsLp.topMargin = UiStyle.dp(act, 12);
        sheet.body.addView(chips, chipsLp);

        firstField.selectAll();
        sheet.addButtons(act.getString(R.string.action_ok),
                () -> {
                    if (callback != null)
                        callback.onText(firstField.getText().toString(),
                                secondField.getText().toString());
                },
                act.getString(R.string.action_cancel), null, false);
        sheet.focusField = firstField;
        return sheet.build();
    }

    // New profile: name field + template rows instead of the legacy Spinner.
    public static Dialog newProfile(Activity act, NewProfileCallback callback) {
        Sheet sheet = new Sheet(act, R.drawable.ic_tv_modern,
                act.getString(R.string.action_new), null);

        EditText nameField = sheet.addField(act.getString(R.string.enter_profile_name),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS
                        | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);

        TextView label = new TextView(act);
        label.setText(R.string.select_screen_type);
        label.setTextSize(sheet.tvUi ? 15f : 13f);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setTextColor(sheet.pal.textSub);
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelLp.topMargin = UiStyle.dp(act, 16);
        labelLp.bottomMargin = UiStyle.dp(act, 8);
        label.setPadding(UiStyle.dp(act, 2), 0, UiStyle.dp(act, 2), 0);
        sheet.body.addView(label, labelLp);

        String[] templates = act.getResources().getStringArray(R.array.new_profile_templates);
        final int[] selectedPos = {0};
        LinearLayout options = new LinearLayout(act);
        options.setOrientation(LinearLayout.VERTICAL);
        final LinearLayout[] rows = new LinearLayout[templates.length];
        for (int i = 0; i < templates.length; i++) {
            final int index = i;
            LinearLayout row = sheet.optionRow(templates[i], i == 0);
            rows[i] = row;
            row.setOnClickListener(v -> {
                selectedPos[0] = index;
                for (int j = 0; j < rows.length; j++)
                    sheet.styleOptionRow(rows[j], templates[j], j == index);
            });
            options.addView(row);
        }
        sheet.addScrollable(options);

        sheet.addButtons(act.getString(R.string.action_ok),
                () -> {
                    if (callback != null)
                        callback.onCreate(nameField.getText().toString(), selectedPos[0]);
                },
                act.getString(R.string.action_cancel), null, false);
        sheet.focusField = nameField;
        return sheet.build();
    }

    // Intercept a framework ListPreference / EditTextPreference click and
    // show the modern sheet instead of the legacy gray dialog. Returns
    // true when handled. Value application goes through
    // callChangeListener + setValue/setText, exactly like the framework
    // dialog, so summaries, persistence and change listeners all fire.
    public static boolean handlePreference(Activity act, Preference preference) {
        if (act == null || preference == null || !preference.isEnabled())
            return false;
        if (preference instanceof ListPreference) {
            final ListPreference list = (ListPreference) preference;
            CharSequence[] entries = list.getEntries();
            CharSequence[] entryValues = list.getEntryValues();
            if (entries == null || entryValues == null)
                return false;
            String[] values = new String[entryValues.length];
            for (int i = 0; i < entryValues.length; i++)
                values[i] = entryValues[i] != null ? entryValues[i].toString() : null;
            choice(act, iconForKey(list.getKey()), list.getTitle(), entries, values,
                    list.getValue(), (index, value) -> {
                        if (list instanceof ModernListPreference)
                            ((ModernListPreference) list).applyValue(value);
                        else if (value != null)
                            list.setValue(value);
                    }).show();
            return true;
        }
        if (preference instanceof EditTextPreference) {
            final EditTextPreference edit = (EditTextPreference) preference;
            int inputType = edit.getEditText() != null
                    ? edit.getEditText().getInputType() : InputType.TYPE_CLASS_TEXT;
            textInput(act, iconForKey(edit.getKey()), edit.getTitle(), edit.getText(),
                    edit.getTitle(), inputType, true, text -> {
                        if (edit instanceof ModernEditTextPreference)
                            ((ModernEditTextPreference) edit).applyText(text);
                        else
                            edit.setText(text);
                    }).show();
            return true;
        }
        return false;
    }


    // kabu.30: restyle a framework PreferenceScreen (profile edit,
    // overscan, notification / Tasker settings) as modern cards to match
    // the rest of the app, instead of the flat legacy list rows.
    public static void stylePreferenceScreen(Activity act, PreferenceScreen screen,
                                             ListView list) {
        if (act == null || screen == null)
            return;
        stylePreferenceGroup(screen);
        if (list != null) {
            list.setDivider(null);
            list.setDividerHeight(0);
            list.setSelector(new ColorDrawable(Color.TRANSPARENT));
            list.setBackgroundColor(UiStyle.palette(act).bg);
            list.setClipToPadding(false);
            int pad = UiStyle.dp(act, 6);
            list.setPadding(list.getPaddingLeft(), pad,
                    list.getPaddingRight(), list.getPaddingBottom());
            if (list.getAdapter() instanceof android.widget.BaseAdapter)
                ((android.widget.BaseAdapter) list.getAdapter()).notifyDataSetChanged();
        }
    }

    private static void stylePreferenceGroup(PreferenceGroup group) {
        for (int i = 0; i < group.getPreferenceCount(); i++) {
            Preference pref = group.getPreference(i);
            if (pref instanceof PreferenceCategory) {
                pref.setLayoutResource(R.layout.pref_modern_category);
                stylePreferenceGroup((PreferenceGroup) pref);
            } else if (pref instanceof PreferenceGroup) {
                stylePreferenceGroup((PreferenceGroup) pref);
            } else {
                pref.setLayoutResource(R.layout.pref_modern_item);
                if (pref instanceof CheckBoxPreference)
                    pref.setWidgetLayoutResource(R.layout.pref_modern_checkbox_widget);
            }
        }
    }

    public static int iconForKey(String key) {
        if (key == null)
            return R.drawable.ic_tune_modern;
        switch (key) {
            case "size":
            case "temp_size":
                return R.drawable.ic_aspect_ratio_modern;
            case "density":
            case "temp_density":
                return R.drawable.ic_display_modern;
            case "hdmi_rotation":
            case "temp_hdmi_rotation":
            case "rotation_lock_new":
            case "temp_rotation_lock_new":
                return R.drawable.ic_rotation_modern;
            case "screen_timeout":
            case "temp_screen_timeout":
                return R.drawable.ic_timer_modern;
            case "immersive_new":
            case "temp_immersive_new":
                return R.drawable.ic_fullscreen_modern;
            case "ui_refresh":
                return R.drawable.ic_reset_modern;
            case "profile_name":
                return R.drawable.ic_tv_modern;
            default:
                return R.drawable.ic_tune_modern;
        }
    }

    public static Button positiveButton(Dialog dialog) {
        if (dialog == null || dialog.getWindow() == null)
            return null;
        View found = findTagged(dialog.getWindow().getDecorView());
        return found instanceof Button ? (Button) found : null;
    }

    private static View findTagged(View view) {
        if (view == null)
            return null;
        if (Integer.valueOf(TAG_POSITIVE).equals(view.getTag()))
            return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findTagged(group.getChildAt(i));
                if (found != null)
                    return found;
            }
        }
        return null;
    }

    private static int parseInt(String s) {
        try {
            return Integer.parseInt(s != null ? s.trim() : "");
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // ------------------------------------------------------------------
    // Sheet scaffold
    // ------------------------------------------------------------------

    private static final class Sheet {
        final Activity act;
        final UiStyle.Palette pal;
        final boolean tvUi;
        final Dialog dialog;
        final LinearLayout sheetView;
        final LinearLayout body;
        View initialFocus;
        EditText focusField;

        Sheet(Activity act, int iconRes, CharSequence title, CharSequence subtitle) {
            this.act = act;
            this.pal = UiStyle.palette(act);
            this.tvUi = UiStyle.isTvUi(act);
            this.dialog = new Dialog(act);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

            sheetView = new LinearLayout(act);
            sheetView.setOrientation(LinearLayout.VERTICAL);
            sheetView.setBackground(UiStyle.roundBg(act, pal.card, 28f,
                    UiStyle.alpha(pal.outline, 100)));
            sheetView.setPadding(UiStyle.dp(act, 18), UiStyle.dp(act, 12),
                    UiStyle.dp(act, 18), UiStyle.dp(act, 16));
            sheetView.setElevation(UiStyle.dp(act, 10));

            View handle = new View(act);
            handle.setBackground(UiStyle.roundBg(act, UiStyle.alpha(pal.outline, 155), 3f, 0));
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                    UiStyle.dp(act, 40), UiStyle.dp(act, 5));
            hlp.gravity = Gravity.CENTER_HORIZONTAL;
            hlp.bottomMargin = UiStyle.dp(act, 12);
            sheetView.addView(handle, hlp);

            LinearLayout header = new LinearLayout(act);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            header.setPadding(UiStyle.dp(act, 2), 0, UiStyle.dp(act, 2), UiStyle.dp(act, 6));

            FrameLayout iconBox = new FrameLayout(act);
            iconBox.setBackground(UiStyle.roundBg(act, pal.primaryContainer, 12f, 0));
            ImageView icon = new ImageView(act);
            icon.setImageResource(iconRes != 0 ? iconRes : R.drawable.ic_info_modern);
            icon.setImageTintList(ColorStateList.valueOf(pal.onPrimaryContainer));
            iconBox.addView(icon, new FrameLayout.LayoutParams(
                    UiStyle.dp(act, 20), UiStyle.dp(act, 20), Gravity.CENTER));
            LinearLayout.LayoutParams ibLp = new LinearLayout.LayoutParams(
                    UiStyle.dp(act, 36), UiStyle.dp(act, 36));
            ibLp.setMarginEnd(UiStyle.dp(act, 12));
            header.addView(iconBox, ibLp);

            LinearLayout titleCol = new LinearLayout(act);
            titleCol.setOrientation(LinearLayout.VERTICAL);
            TextView titleTv = new TextView(act);
            titleTv.setText(title);
            titleTv.setTextSize(tvUi ? 21f : 19f);
            titleTv.setTypeface(Typeface.DEFAULT_BOLD);
            titleTv.setTextColor(pal.text);
            titleCol.addView(titleTv);
            if (subtitle != null && subtitle.length() > 0) {
                TextView subTv = new TextView(act);
                subTv.setText(subtitle);
                subTv.setTextSize(tvUi ? 14f : 12f);
                subTv.setTextColor(pal.textSub);
                titleCol.addView(subTv);
            }
            header.addView(titleCol, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            sheetView.addView(header);

            body = new LinearLayout(act);
            body.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams bodyLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bodyLp.topMargin = UiStyle.dp(act, 8);
            sheetView.addView(body, bodyLp);
        }

        void addMessage(CharSequence message) {
            TextView tv = new TextView(act);
            tv.setText(message);
            tv.setTextSize(tvUi ? 16f : 14.5f);
            tv.setLineSpacing(0f, 1.25f);
            tv.setTextColor(pal.textSub);
            tv.setMovementMethod(LinkMovementMethod.getInstance());
            tv.setLinkTextColor(pal.primary);
            tv.setPadding(UiStyle.dp(act, 2), UiStyle.dp(act, 2),
                    UiStyle.dp(act, 2), UiStyle.dp(act, 4));

            ScrollView scroll = new ScrollView(act);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.addView(tv);
            body.addView(scroll, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            capScrollHeight(scroll, tvUi ? 0.52f : 0.46f);
        }

        CheckBox addCheckbox(CharSequence text, boolean checked) {
            CheckBox checkBox = new CheckBox(act);
            checkBox.setText(text);
            checkBox.setChecked(checked);
            checkBox.setTextSize(tvUi ? 16f : 14.5f);
            checkBox.setTextColor(pal.text);
            checkBox.setButtonTintList(ColorStateList.valueOf(pal.primary));
            checkBox.setPadding(UiStyle.dp(act, 2), UiStyle.dp(act, 10),
                    UiStyle.dp(act, 2), UiStyle.dp(act, 2));
            body.addView(checkBox, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return checkBox;
        }

        EditText newField(CharSequence hint, int inputType) {
            EditText field = new EditText(act);
            field.setHint(hint);
            field.setInputType(inputType);
            field.setSingleLine(true);
            field.setImeOptions(EditorInfo.IME_ACTION_DONE);
            field.setTextSize(tvUi ? 17f : 15.5f);
            field.setTextColor(pal.text);
            field.setHintTextColor(UiStyle.alpha(pal.textSub, 170));
            field.setHighlightColor(UiStyle.alpha(pal.primary, 90));
            int hp = UiStyle.dp(act, 16);
            int vp = UiStyle.dp(act, tvUi ? 15 : 13);
            field.setPadding(hp, vp, hp, vp);
            field.setMinHeight(UiStyle.dp(act, tvUi ? 56 : 50));
            StateListDrawable bg = new StateListDrawable();
            bg.addState(new int[]{android.R.attr.state_focused},
                    UiStyle.roundBg(act, pal.cardAlt, 16f, pal.primary,
                            Math.max(2, UiStyle.dp(act, 2))));
            bg.addState(new int[]{},
                    UiStyle.roundBg(act, pal.cardAlt, 16f, UiStyle.alpha(pal.outline, 80)));
            field.setBackground(bg);
            return field;
        }

        EditText addField(CharSequence hint, int inputType) {
            EditText field = newField(hint, inputType);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = UiStyle.dp(act, 6);
            body.addView(field, lp);
            return field;
        }

        LinearLayout optionRow(CharSequence label, boolean selected) {
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setFocusable(true);
            row.setFocusableInTouchMode(false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = UiStyle.dp(act, 8);
            row.setLayoutParams(lp);
            styleOptionRow(row, label, selected);
            UiStyle.attachPressScale(row);
            UiStyle.attachFocusScale(row);
            return row;
        }

        void styleOptionRow(LinearLayout row, CharSequence label, boolean selected) {
            row.removeAllViews();
            int hp = UiStyle.dp(act, tvUi ? 18 : 14);
            int vp = UiStyle.dp(act, tvUi ? 15 : 12);
            row.setPadding(hp, vp, hp, vp);
            row.setBackground(UiStyle.focusableCardBg(act, pal,
                    selected ? pal.primaryContainer : pal.cardAlt, 16f,
                    selected ? UiStyle.alpha(pal.primary, 120) : 0));

            TextView tv = new TextView(act);
            tv.setText(label);
            tv.setTextSize(tvUi ? 17.5f : 15f);
            tv.setTypeface(selected ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            tv.setTextColor(selected ? pal.onPrimaryContainer : pal.text);
            tv.setMaxLines(2);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            row.addView(tv, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (selected) {
                ImageView check = new ImageView(act);
                check.setImageResource(R.drawable.ic_check_circle_modern);
                check.setImageTintList(ColorStateList.valueOf(pal.primary));
                row.addView(check, new LinearLayout.LayoutParams(
                        UiStyle.dp(act, 20), UiStyle.dp(act, 20)));
            }
        }

        void addScrollable(LinearLayout options) {
            ScrollView scroll = new ScrollView(act);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.addView(options);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = UiStyle.dp(act, 4);
            body.addView(scroll, lp);
            capScrollHeight(scroll, tvUi ? 0.52f : 0.44f);
        }

        private void capScrollHeight(ScrollView scroll, float fraction) {
            DisplayMetrics dm = act.getResources().getDisplayMetrics();
            final int maxHeight = (int) (dm.heightPixels * fraction);
            scroll.post(() -> {
                if (scroll.getHeight() > maxHeight) {
                    ViewGroup.LayoutParams lp = scroll.getLayoutParams();
                    lp.height = maxHeight;
                    scroll.setLayoutParams(lp);
                }
            });
        }

        Button chip(String label) {
            Button chip = new Button(act);
            chip.setText(label);
            chip.setAllCaps(false);
            chip.setTextSize(tvUi ? 15f : 13.5f);
            chip.setTypeface(Typeface.DEFAULT_BOLD);
            chip.setStateListAnimator(null);
            chip.setTextColor(pal.primary);
            chip.setBackground(UiStyle.focusableCardBg(act, pal, pal.cardAlt, 999f,
                    UiStyle.alpha(pal.outline, 80)));
            chip.setMinHeight(UiStyle.dp(act, tvUi ? 46 : 40));
            chip.setPadding(UiStyle.dp(act, 6), 0, UiStyle.dp(act, 6), 0);
            UiStyle.attachPressScale(chip);
            UiStyle.attachFocusScale(chip);
            return chip;
        }

        // Pill buttons: secondary (cardAlt) left, filled primary right.
        // Either may be null; a lone button spans the full width.
        void addButtons(CharSequence positiveText, Runnable onPositive,
                        CharSequence negativeText, Runnable onNegative,
                        boolean dangerPositive) {
            if (positiveText == null && negativeText == null)
                return;
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowLp.topMargin = UiStyle.dp(act, 14);
            sheetView.addView(row, rowLp);

            if (negativeText != null) {
                Button negative = pillButton(negativeText, false, false);
                negative.setOnClickListener(v -> {
                    dialog.dismiss();
                    if (onNegative != null) onNegative.run();
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                if (positiveText != null)
                    lp.setMarginEnd(UiStyle.dp(act, 10));
                row.addView(negative, lp);
                if (initialFocus == null && positiveText == null)
                    initialFocus = negative;
            }
            if (positiveText != null) {
                Button positive = pillButton(positiveText, true, dangerPositive);
                positive.setTag(TAG_POSITIVE);
                positive.setOnClickListener(v -> {
                    dialog.dismiss();
                    if (onPositive != null) onPositive.run();
                });
                row.addView(positive, new LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                if (initialFocus == null)
                    initialFocus = positive;
            }
        }

        private Button pillButton(CharSequence text, boolean filled, boolean danger) {
            Button button = new Button(act);
            button.setText(text);
            button.setAllCaps(false);
            button.setTextSize(tvUi ? 16f : 14.5f);
            button.setTypeface(Typeface.DEFAULT_BOLD);
            button.setStateListAnimator(null);
            button.setMaxLines(1);
            button.setEllipsize(TextUtils.TruncateAt.END);
            if (filled) {
                int bg = danger ? pal.danger : pal.primary;
                int fg = danger ? (pal.dark ? 0xFF601410 : Color.WHITE) : pal.onPrimary;
                button.setTextColor(fg);
                button.setBackground(UiStyle.focusableRippleBg(act, bg, 18f, 0,
                        bg, UiStyle.blend(bg, Color.WHITE, 0.18f),
                        UiStyle.alpha(Color.WHITE, 70)));
            } else {
                button.setTextColor(pal.primary);
                button.setBackground(UiStyle.focusableCardBg(act, pal, pal.cardAlt, 18f,
                        UiStyle.alpha(pal.outline, 100)));
            }
            button.setMinHeight(UiStyle.dp(act, tvUi ? 54 : 48));
            button.setPadding(UiStyle.dp(act, 12), 0, UiStyle.dp(act, 12), 0);
            UiStyle.attachPressScale(button);
            UiStyle.attachFocusScale(button);
            return button;
        }

        Dialog build() {
            dialog.setContentView(sheetView);
            Window w = dialog.getWindow();
            if (w != null) {
                w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
                DisplayMetrics dm = act.getResources().getDisplayMetrics();
                WindowManager.LayoutParams lp = w.getAttributes();
                lp.width = tvUi
                        ? Math.min(UiStyle.dp(act, 640), (int) (dm.widthPixels * 0.86f))
                        : (UiStyle.isLargeScreen(act)
                            ? Math.min(UiStyle.dp(act, 560), (int) (dm.widthPixels * 0.85f))
                            : (int) (dm.widthPixels * 0.94f));
                lp.gravity = (tvUi ? Gravity.CENTER : Gravity.BOTTOM) | Gravity.CENTER_HORIZONTAL;
                lp.y = tvUi ? 0 : UiStyle.dp(act, 16);
                lp.dimAmount = 0.45f;
                w.setAttributes(lp);
                w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            }
            dialog.setOnShowListener(d -> {
                sheetView.setAlpha(0f);
                sheetView.setTranslationY(UiStyle.dp(act, 28));
                sheetView.animate().alpha(1f).translationY(0f).setDuration(220).start();
                if (focusField != null) {
                    focusField.requestFocus();
                    focusField.post(() -> {
                        InputMethodManager imm = (InputMethodManager)
                                act.getSystemService(Context.INPUT_METHOD_SERVICE);
                        if (imm != null)
                            imm.showSoftInput(focusField, InputMethodManager.SHOW_IMPLICIT);
                    });
                } else if (tvUi && initialFocus != null) {
                    initialFocus.post(initialFocus::requestFocus);
                }
            });
            return dialog;
        }
    }
}
