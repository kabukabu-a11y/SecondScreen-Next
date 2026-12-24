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

package com.farmerbb.secondscreen.fragment;

import android.app.Activity;
import android.app.DialogFragment;
import android.app.Fragment;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.farmerbb.secondscreen.R;
import com.farmerbb.secondscreen.activity.DebugModeActivity;
import com.farmerbb.secondscreen.activity.MainActivity;
import com.farmerbb.secondscreen.fragment.dialog.NewProfileDialogFragment;
import com.farmerbb.secondscreen.service.DisplayConnectionService;
import com.farmerbb.secondscreen.ui.ModernQuickActionsDialog;
import com.farmerbb.secondscreen.ui.QuickActionsEngine;
import com.farmerbb.secondscreen.ui.UiStyle;
import com.farmerbb.secondscreen.util.ForkFeatures;
import com.farmerbb.secondscreen.util.U;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

import java.io.IOException;
import java.util.Locale;

// Fragment launched as part of MainActivity that shows a list of profiles and
// a prominent status + quick-actions card. Preserves all broadcasts, long-press
// edit, and 10-tap debug mode. Bottom navigation lives in MainActivity.
public final class ProfileListFragment extends Fragment {

    private int lastBottomInset = 0;
    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private DisplayManager.DisplayListener displayListener;

    private final class ListNotesReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (getActivity() != null && getView() != null) {
                listProfiles();
                updateStatusActionCard(getView());
            }
        }
    }

    IntentFilter filter = new IntentFilter(U.LIST_PROFILES);
    ListNotesReceiver receiver = new ListNotesReceiver();

    public interface Listener {
        void viewProfile(String filename);
        void editProfile(String filename);
        SharedPreferences getPrefCurrent();
        SharedPreferences getPrefQuickActions();
        TextView getHelperText();
        boolean isDebugModeEnabled(boolean isClick);
    }

    Listener listener;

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
        return inflater.inflate(R.layout.fragment_profile_list, container, false);
    }

    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        super.onActivityCreated(savedInstanceState);
        setRetainInstance(true);
        setHasOptionsMenu(false);
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        setupStatusActionCardButtons(view);
        if (getActivity() instanceof MainActivity)
            lastBottomInset = ((MainActivity) getActivity()).getLastBottomInset();
        applyBottomInset(lastBottomInset);
        listProfiles();
        updateStatusActionCard(view);
    }

    private void setupStatusActionCardButtons(View root) {
        Activity act = getActivity();
        if (act == null || root == null)
            return;
        UiStyle.Palette pal = UiStyle.palette(act);

        boolean tvUi = UiStyle.isTvUi(act);
        View card = root.findViewById(R.id.statusActionCard);
        if (card != null)
            UiStyle.animateCardEnter(card, 0);

        TextView displayTv = root.findViewById(R.id.statusDisplayText);
        if (tvUi && displayTv != null)
            displayTv.setTextSize(20f);

        Button quickBtn = root.findViewById(R.id.btnQuickActions);
        if (quickBtn != null) {
            quickBtn.setTextColor(pal.onPrimary);
            quickBtn.setBackground(UiStyle.focusableRippleBg(act, pal.primary, 20f, 0,
                    pal.onPrimaryContainer, UiStyle.blend(pal.primary, Color.BLACK, 0.14f),
                    UiStyle.alpha(Color.WHITE, 55)));
            if (tvUi) {
                quickBtn.setTextSize(16f);
                quickBtn.getLayoutParams().height = UiStyle.dp(act, 54);
            }
            UiStyle.attachPressScale(quickBtn);
            UiStyle.attachFocusScale(quickBtn);
            quickBtn.setOnClickListener(v -> ModernQuickActionsDialog.show(act, () -> {
                if (getView() != null) {
                    listProfiles();
                    updateStatusActionCard(getView());
                }
            }, null));
        }

        Button blackBtn = root.findViewById(R.id.btnQuickBlack);
        if (blackBtn != null) {
            blackBtn.setTextColor(pal.onPrimaryContainer);
            blackBtn.setBackground(UiStyle.focusableCardBg(act, pal, pal.primaryContainer,
                    20f, UiStyle.alpha(pal.primary, 90)));
            if (tvUi) {
                blackBtn.setTextSize(15f);
                blackBtn.getLayoutParams().height = UiStyle.dp(act, 54);
            }
            UiStyle.attachPressScale(blackBtn);
            UiStyle.attachFocusScale(blackBtn);
            blackBtn.setOnClickListener(v -> {
                if (ForkFeatures.blackModeNeedsRestore(act)) {
                    // Turning off / recovering: never gate this behind a dialog.
                    ForkFeatures.toggleBlackModeAsync(act);
                    scheduleStatusRefresh();
                } else {
                    // kabu.25: explain how to get the panel back before it
                    // goes dark, so nobody is left tapping blind.
                    new AlertDialog.Builder(act)
                            .setTitle(R.string.ui_black_confirm_title)
                            .setMessage(R.string.ui_black_confirm_message)
                            .setPositiveButton(R.string.ui_black_confirm_positive, (d, w) -> {
                                ForkFeatures.toggleBlackModeAsync(act);
                                scheduleStatusRefresh();
                            })
                            .setNegativeButton(android.R.string.cancel, null)
                            .show();
                }
            });
        }

        Button turnOffBtn = root.findViewById(R.id.btnQuickTurnOff);
        if (turnOffBtn != null) {
            turnOffBtn.setTextColor(pal.danger);
            turnOffBtn.setBackground(UiStyle.focusableRippleBg(act, pal.cardAlt, 20f,
                    UiStyle.alpha(pal.danger, 110), pal.danger,
                    UiStyle.blend(pal.cardAlt, pal.danger, 0.16f),
                    UiStyle.alpha(pal.danger, 36)));
            if (tvUi) {
                turnOffBtn.setTextSize(15f);
                turnOffBtn.getLayoutParams().height = UiStyle.dp(act, 54);
            }
            UiStyle.attachPressScale(turnOffBtn);
            UiStyle.attachFocusScale(turnOffBtn);
            turnOffBtn.setOnClickListener(v -> {
                QuickActionsEngine.runResetSettings(act);
                uiHandler.postDelayed(() -> {
                    if (getView() != null && isAdded()) {
                        listProfiles();
                        updateStatusActionCard(getView());
                    }
                }, 250);
            });
        }
    }

    private void scheduleStatusRefresh() {
        uiHandler.postDelayed(() -> {
            if (getView() != null && isAdded())
                updateStatusActionCard(getView());
        }, 350);
    }

    public void refreshStatusAndList() {
        if (getView() == null || getActivity() == null)
            return;
        listProfiles();
        updateStatusActionCard(getView());
    }

    private void updateStatusActionCard(View root) {
        Activity act = getActivity();
        if (act == null || root == null)
            return;
        UiStyle.Palette pal = UiStyle.palette(act);

        View dot = root.findViewById(R.id.statusDot);
        TextView displayTv = root.findViewById(R.id.statusDisplayText);
        TextView profileChip = root.findViewById(R.id.statusProfileChip);
        TextView blackChip = root.findViewById(R.id.statusBlackChip);
        TextView dongleChip = root.findViewById(R.id.statusDongleChip);
        Button blackBtn = root.findViewById(R.id.btnQuickBlack);
        Button turnOffBtn = root.findViewById(R.id.btnQuickTurnOff);

        DisplayManager dm = (DisplayManager) act.getSystemService(Context.DISPLAY_SERVICE);
        int externalCount = DisplayConnectionService.countExternalDisplays(dm);
        SharedPreferences prefMain = U.getPrefMain(act);
        SharedPreferences prefCurrent = listener != null ? listener.getPrefCurrent() : U.getPrefCurrent(act);
        SharedPreferences prefQuick = listener != null ? listener.getPrefQuickActions() : U.getPrefQuickActions(act);

        boolean connected = externalCount > 0;
        if (dot != null) {
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(connected ? pal.ok : UiStyle.alpha(pal.outline, 190));
            dot.setBackground(circle);
        }
        if (displayTv != null) {
            if (connected) {
                String name = prefMain.getString(ForkFeatures.KEY_LAST_DISPLAY_NAME, null);
                if (name != null && !name.trim().isEmpty()) {
                    displayTv.setText(getString(R.string.ui_status_display_connected, name));
                } else {
                    displayTv.setText(getString(R.string.ui_status_display_connected_count, externalCount));
                }
            } else {
                displayTv.setText(R.string.ui_status_display_disconnected);
            }
        }

        boolean isActive = !prefCurrent.getBoolean("not_active", true);
        boolean quickActive = prefQuick.getBoolean("quick_actions_active", false);
        if (profileChip != null) {
            if (isActive) {
                String file = prefCurrent.getString("filename", "0");
                String title = null;
                if ("quick_actions".equals(file)) {
                    title = prefQuick.getString("profile_name", getString(R.string.label_quick_actions));
                } else if (!"0".equals(file)) {
                    try {
                        title = U.getProfileTitle(act, file);
                    } catch (IOException ignored) {}
                }
                if (title == null || title.trim().isEmpty())
                    title = getString(R.string.label_profile_active);
                profileChip.setText(getString(R.string.ui_status_profile_active, title));
                profileChip.setBackground(UiStyle.roundBg(act, pal.primaryContainer, 24f, 0));
                profileChip.setTextColor(pal.onPrimaryContainer);
            } else {
                profileChip.setText(R.string.ui_status_profile_none);
                profileChip.setBackground(UiStyle.roundBg(act, pal.cardAlt, 24f,
                        UiStyle.alpha(pal.outline, 70)));
                profileChip.setTextColor(pal.textSub);
            }
        }

        boolean blackSupported = ForkFeatures.blackModeSupported();
        // kabu.25: distinguish "panel is actually black" (ACTIVE) from
        // leftover recovery markers (PENDING / saved doze keys). The chip
        // used to say "pending recovery" before the button was ever pressed.
        boolean blackActive = ForkFeatures.isBlackModeActive(act);
        boolean blackNeedsRestore = ForkFeatures.blackModeNeedsRestore(act);
        if (blackChip != null) {
            if (blackSupported || blackNeedsRestore) {
                blackChip.setVisibility(View.VISIBLE);
                if (blackActive && connected) {
                    blackChip.setText(R.string.ui_status_black_on);
                    blackChip.setTextColor(pal.primary);
                } else if (blackNeedsRestore) {
                    // Black (or half-restored) with no display: recovery state.
                    blackChip.setText(R.string.ui_status_black_pending);
                    blackChip.setTextColor(pal.danger);
                } else if (!connected) {
                    blackChip.setText(R.string.ui_status_black_off_disconnected);
                    blackChip.setTextColor(pal.textSub);
                } else {
                    blackChip.setText(R.string.ui_status_black_off);
                    blackChip.setTextColor(pal.textSub);
                }
            } else {
                blackChip.setVisibility(View.GONE);
            }
        }

        if (dongleChip != null) {
            boolean dongleOn = ForkFeatures.usbDongleEnabled(act);
            if (dongleOn) {
                dongleChip.setVisibility(View.VISIBLE);
                dongleChip.setText(R.string.ui_status_dongle_on);
                dongleChip.setTextColor(connected ? pal.ok : pal.textSub);
            } else {
                dongleChip.setVisibility(View.GONE);
            }
        }

        if (blackBtn != null) {
            blackBtn.setVisibility(blackSupported || blackNeedsRestore
                    ? View.VISIBLE : View.GONE);
            // kabu.25: black screen only makes sense with an external
            // display. Disable turning it ON while disconnected (the panel
            // would just go dark with no picture anywhere), but always
            // allow turning it OFF / recovering.
            boolean canToggle = connected || blackNeedsRestore;
            blackBtn.setEnabled(canToggle);
            blackBtn.setText(blackNeedsRestore
                    ? R.string.ui_quick_black_off : R.string.ui_quick_black_on);
            blackBtn.setContentDescription(canToggle
                    ? getString(blackNeedsRestore
                            ? R.string.ui_quick_black_off : R.string.ui_quick_black_on)
                    : getString(R.string.ui_quick_black_needs_display));
            if (canToggle) {
                blackBtn.setTextColor(pal.onPrimaryContainer);
                blackBtn.setBackground(UiStyle.focusableCardBg(act, pal, pal.primaryContainer,
                        20f, UiStyle.alpha(pal.primary, 90)));
                blackBtn.setAlpha(1f);
            } else {
                // Clearly disabled: muted surface + secondary text (the old
                // pale-blue/white combo was hard to read).
                blackBtn.setTextColor(pal.textSub);
                blackBtn.setBackground(UiStyle.roundBg(act, pal.cardAlt, 20f,
                        UiStyle.alpha(pal.outline, 90)));
                blackBtn.setAlpha(0.55f);
            }
        }

        if (turnOffBtn != null)
            turnOffBtn.setVisibility((isActive || quickActive) ? View.VISIBLE : View.GONE);
    }

    public void applyBottomInset(int bottomInsetPx) {
        lastBottomInset = bottomInsetPx;
        if (getView() == null || getActivity() == null)
            return;
        View fab = getView().findViewById(R.id.button_floating_action);
        if (fab != null && fab.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) fab.getLayoutParams();
            lp.bottomMargin = UiStyle.dp(getActivity(), 102) + bottomInsetPx;
            fab.setLayoutParams(lp);
        }
        View body = getView().findViewById(R.id.profileListScrollBody);
        if (body != null) {
            body.setPadding(body.getPaddingLeft(), body.getPaddingTop(),
                    body.getPaddingRight(),
                    UiStyle.dp(getActivity(), 120) + bottomInsetPx);
        }
    }

    @Override
    public void onResume() {
        super.onResume();

        if (getId() == R.id.profileViewEdit) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP)
                getActivity().setTitle(getResources().getString(R.string.app_name));
            else
                getActivity().setTitle(" " + getResources().getString(R.string.app_name));

            if (((AppCompatActivity) getActivity()).getSupportActionBar() != null) {
                ((AppCompatActivity) getActivity()).getSupportActionBar().setDisplayHomeAsUpEnabled(false);
                ((AppCompatActivity) getActivity()).getSupportActionBar().setHomeButtonEnabled(false);
            }
            if (getActivity() instanceof MainActivity)
                ((MainActivity) getActivity()).refreshBackCallback();
        }

        refreshStatusAndList();
    }

    @Override
    public void onStart() {
        super.onStart();
        LocalBroadcastManager.getInstance(getActivity()).registerReceiver(receiver, filter);

        DisplayManager dm = (DisplayManager) getActivity().getSystemService(Context.DISPLAY_SERVICE);
        if (dm != null && displayListener == null) {
            displayListener = new DisplayManager.DisplayListener() {
                @Override public void onDisplayAdded(int displayId) { refreshSafe(); }
                @Override public void onDisplayRemoved(int displayId) { refreshSafe(); }
                @Override public void onDisplayChanged(int displayId) { refreshSafe(); }
                private void refreshSafe() {
                    uiHandler.post(() -> {
                        if (isAdded() && getView() != null)
                            updateStatusActionCard(getView());
                    });
                }
            };
            dm.registerDisplayListener(displayListener, uiHandler);
        }

        FloatingActionButton floatingActionButton = getView() != null
                ? getView().findViewById(R.id.button_floating_action)
                : getActivity().findViewById(R.id.button_floating_action);
        if (floatingActionButton != null) {
            floatingActionButton.setImageResource(R.drawable.ic_action_new);
            floatingActionButton.setFocusable(true);
            UiStyle.attachPressScale(floatingActionButton);
            UiStyle.attachFocusScale(floatingActionButton);
            View main = getActivity().findViewById(R.id.layoutMain);
            if (main != null && "main-layout-large".equals(main.getTag()) && getId() == R.id.profileList) {
                floatingActionButton.hide();
            } else {
                floatingActionButton.show();
                floatingActionButton.setOnClickListener(v -> {
                    DialogFragment newProfileFragment = new NewProfileDialogFragment();
                    newProfileFragment.show(getFragmentManager(), "new");
                });
            }
        }
    }

    @Override
    public void onStop() {
        super.onStop();
        LocalBroadcastManager.getInstance(getActivity()).unregisterReceiver(receiver);
        if (displayListener != null && getActivity() != null) {
            DisplayManager dm = (DisplayManager) getActivity().getSystemService(Context.DISPLAY_SERVICE);
            if (dm != null) dm.unregisterDisplayListener(displayListener);
            displayListener = null;
        }
    }

    private String resolveActiveFilename(SharedPreferences prefCurrent) {
        String active = prefCurrent.getString("filename", "0");
        if ("quick_actions".equals(active)) {
            SharedPreferences prefSaved = listener.getPrefQuickActions();
            return prefSaved.getString("original_filename", "0");
        }
        return active;
    }

    private void listProfiles() {
        Activity act = getActivity();
        View root = getView();
        if (act == null || root == null)
            return;
        final TextView helper = root.findViewById(R.id.textView1);
        final LinearLayout container = root.findViewById(R.id.profileCardsContainer);
        final TextView empty = root.findViewById(R.id.empty);
        if (helper == null || container == null)
            return;

        container.removeAllViews();
        final String[][] profileList = U.listProfiles(act);

        if (profileList == null) {
            if (empty != null) {
                empty.setText(getString(R.string.ui_empty_profiles_hint));
                empty.setVisibility(View.VISIBLE);
            }
            if (listener.isDebugModeEnabled(false)) {
                helper.setText(R.string.debug_mode_enabled);
                helper.setTextColor(Color.WHITE);
                helper.setBackground(UiStyle.roundBg(act, 0xFFB3261E, 18f, 0));
                helper.setVisibility(View.VISIBLE);
            } else {
                helper.setText(" ");
                helper.setBackgroundColor(Color.TRANSPARENT);
                helper.setVisibility(View.GONE);
            }
        } else {
            if (empty != null)
                empty.setVisibility(View.GONE);
            helper.setVisibility(View.VISIBLE);

            final int numOfFiles = profileList[1].length;
            SharedPreferences prefCurrent = listener.getPrefCurrent();
            String activeFilename = resolveActiveFilename(prefCurrent);
            LayoutInflater inflater = LayoutInflater.from(act);
            boolean tvUi = UiStyle.isTvUi(act);
            View firstCard = null;

            for (int i = 0; i < numOfFiles; i++) {
                final String filename = profileList[0][i];
                final String title = profileList[1][i];
                boolean isActive = filename.equals(activeFilename);

                View card = inflater.inflate(R.layout.row_layout, container, false);
                TextView profileTitle = card.findViewById(R.id.profileTitle);
                TextView profileSubtitle = card.findViewById(R.id.profileSubtitle);
                TextView initial = card.findViewById(R.id.profileInitial);
                TextView activeBadge = card.findViewById(R.id.profileActiveBadge);

                profileTitle.setText(title);
                if (tvUi) {
                    profileTitle.setTextSize(18.5f);
                    if (profileSubtitle != null)
                        profileSubtitle.setTextSize(13.5f);
                    int pad = UiStyle.dp(act, 18);
                    card.setPadding(pad, pad, pad, pad);
                }
                if (initial != null) {
                    String ch = (title != null && !title.isEmpty())
                            ? title.substring(0, 1).toUpperCase(Locale.getDefault())
                            : "P";
                    initial.setText(ch);
                }
                if (activeBadge != null)
                    activeBadge.setVisibility(isActive ? View.VISIBLE : View.GONE);
                card.setActivated(isActive);
                card.setFocusable(true);
                card.setFocusableInTouchMode(false);

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = UiStyle.dp(act, tvUi ? 12 : 10);
                card.setLayoutParams(lp);

                card.setOnClickListener(v -> {
                    listener.viewProfile(filename);
                    listProfiles();
                    updateStatusActionCard(root);
                });
                card.setOnLongClickListener(v -> {
                    listener.editProfile(filename);
                    listProfiles();
                    updateStatusActionCard(root);
                    return true;
                });

                UiStyle.attachPressScale(card);
                UiStyle.attachFocusScale(card);
                UiStyle.animateCardEnter(card, i);
                container.addView(card);
                if (firstCard == null)
                    firstCard = card;
            }

            if (tvUi && firstCard != null && root.findFocus() == null) {
                final View targetFocus = firstCard;
                targetFocus.post(targetFocus::requestFocus);
            }

            initHelperText(helper, prefCurrent);
        }
        if (profileList == null && UiStyle.isTvUi(act) && root.findFocus() == null) {
            View quickBtn = root.findViewById(R.id.btnQuickActions);
            if (quickBtn != null)
                quickBtn.post(quickBtn::requestFocus);
        }

        // Preserve 10-tap debug mode toggle on helper banner
        helper.setOnClickListener(v -> {
            if (listener.isDebugModeEnabled(true)) {
                helper.setText(profileList == null
                        ? R.string.debug_mode_enabled : R.string.profile_helper_text_debug);
                helper.setTextColor(Color.WHITE);
                helper.setBackground(UiStyle.roundBg(act, 0xFFB3261E, 18f, 0));
            } else {
                if (profileList == null) {
                    helper.setText(" ");
                    helper.setBackgroundColor(Color.TRANSPARENT);
                    helper.setVisibility(View.GONE);
                } else {
                    initHelperText(helper, listener.getPrefCurrent());
                }
            }
        });

        helper.setOnLongClickListener(v -> {
            if (listener.isDebugModeEnabled(false)) {
                Intent intent = new Intent(act, DebugModeActivity.class);
                startActivity(intent);
            }
            return false;
        });
    }

    private void initHelperText(TextView helper, SharedPreferences prefCurrent) {
        if (helper == null || getActivity() == null)
            return;
        if (listener.isDebugModeEnabled(false)) {
            helper.setText(R.string.profile_helper_text_debug);
            helper.setTextColor(Color.WHITE);
            helper.setBackground(UiStyle.roundBg(getActivity(), 0xFFB3261E, 18f, 0));
            return;
        }
        String active = resolveActiveFilename(prefCurrent);
        helper.setText("0".equals(active) ? R.string.profile_helper_text : R.string.profile_helper_text_alt);
        helper.setTextColor(ContextCompat.getColor(getActivity(), R.color.text_color_secondary));
        helper.setBackgroundResource(R.drawable.card_background);
    }
}
