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
import android.app.DialogFragment;
import android.app.Fragment;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import com.farmerbb.secondscreen.R;
import com.farmerbb.secondscreen.activity.DebugModeActivity;
import com.farmerbb.secondscreen.activity.FragmentContainerActivity;
import com.farmerbb.secondscreen.activity.MainActivity;
import com.farmerbb.secondscreen.activity.TaskerQuickActionsActivity;
import com.farmerbb.secondscreen.fragment.dialog.AboutDialogFragment;
import com.farmerbb.secondscreen.fragment.dialog.NewProfileDialogFragment;
import com.farmerbb.secondscreen.ui.UiStyle;
import com.farmerbb.secondscreen.util.U;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;

// Fragment launched as part of MainActivity that shows a list of profiles to load.
// Preserves all existing IDs, broadcasts, long-press edit, and 10-tap debug mode.
public final class ProfileListFragment extends Fragment {

    private int lastBottomInset = 0;

    private final class ListNotesReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            if(getActivity() != null) listProfiles();
        }
    }

    private final class ProfileListAdapter extends ArrayAdapter<String> {
        private final String[] filenames;
        private final String activeFilename;

        private ProfileListAdapter(Context context, ArrayList<String> notes,
                                   String[] filenames, String activeFilename) {
            super(context, R.layout.row_layout, notes);
            this.filenames = filenames;
            this.activeFilename = activeFilename;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            String profile = getItem(position);
            if(convertView == null) {
                convertView = LayoutInflater.from(getContext()).inflate(R.layout.row_layout, parent, false);
                UiStyle.attachPressScale(convertView);
            }
            TextView profileTitle = convertView.findViewById(R.id.profileTitle);
            TextView initial = convertView.findViewById(R.id.profileInitial);
            TextView activeBadge = convertView.findViewById(R.id.profileActiveBadge);

            profileTitle.setText(profile);
            if(initial != null) {
                String ch = (profile != null && !profile.isEmpty())
                        ? profile.substring(0, 1).toUpperCase(Locale.getDefault())
                        : "P";
                initial.setText(ch);
            }
            boolean isActive = filenames != null
                    && position < filenames.length
                    && filenames[position].equals(activeFilename);
            if(activeBadge != null)
                activeBadge.setVisibility(isActive ? View.VISIBLE : View.GONE);
            convertView.setActivated(isActive);
            return convertView;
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
        setHasOptionsMenu(true);
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        setupGlassBar(view);
        applyBottomInset(lastBottomInset);
    }

    private void setupGlassBar(View root) {
        Activity act = getActivity();
        if(act == null)
            return;
        FrameLayout host = root.findViewById(R.id.profileGlassBarHost);
        ViewGroup sampleSource = root.findViewById(R.id.profileListContent);
        if(host == null)
            return;
        View main = act.findViewById(R.id.layoutMain);
        boolean isLargeDualPane = main != null && "main-layout-large".equals(main.getTag());
        if(isLargeDualPane && getId() == R.id.profileList) {
            host.setVisibility(View.GONE);
            return;
        }
        host.removeAllViews();
        UiStyle.Palette pal = UiStyle.palette(act);
        View glassBg = UiStyle.createGlassSurface(act, sampleSource, pal, 31f, false);
        host.addView(glassBg, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Content layer sits strictly above glassBg (elevation 9dp > glass 8dp)
        // so Android never blurs the labels under the glass body.
        LinearLayout barRow = new LinearLayout(act);
        barRow.setOrientation(LinearLayout.HORIZONTAL);
        barRow.setGravity(Gravity.CENTER_VERTICAL);
        barRow.setElevation(UiStyle.dp(act, 9));
        barRow.setPadding(UiStyle.dp(act, 8), 0, UiStyle.dp(act, 8), 0);

        barRow.addView(makeGlassNavBtn(act, pal, getString(R.string.ui_nav_quick), () -> {
            Intent intentQuick = new Intent(act, TaskerQuickActionsActivity.class);
            intentQuick.putExtra("launched-from-app", true);
            startActivity(intentQuick);
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        barRow.addView(makeGlassNavBtn(act, pal, getString(R.string.ui_nav_settings), () -> {
            Intent intentSettings = new Intent(act, FragmentContainerActivity.class);
            intentSettings.putExtra("tag", "SettingsFragment");
            startActivity(intentSettings);
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        barRow.addView(makeGlassNavBtn(act, pal, getString(R.string.ui_nav_about), () -> {
            DialogFragment aboutFragment = new AboutDialogFragment();
            aboutFragment.show(getFragmentManager(), "about");
        }), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

        host.addView(barRow, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        UiStyle.animateCardEnter(host, 1);
    }

    private TextView makeGlassNavBtn(Activity act, UiStyle.Palette pal, String label, Runnable action) {
        TextView tv = new TextView(act);
        tv.setText(label);
        tv.setTextSize(13f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setTextColor(pal.onPrimaryContainer);
        tv.setGravity(Gravity.CENTER);
        tv.setMaxLines(1);
        tv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tv.setBackground(UiStyle.rippleBg(act, Color.TRANSPARENT, 24f, 0, UiStyle.alpha(pal.primary, 40)));
        tv.setOnClickListener(v -> action.run());
        UiStyle.attachPressScale(tv);
        return tv;
    }

    public void applyBottomInset(int bottomInsetPx) {
        lastBottomInset = bottomInsetPx;
        if(getView() == null || getActivity() == null)
            return;
        View host = getView().findViewById(R.id.profileGlassBarHost);
        boolean glassVisible = host != null && host.getVisibility() == View.VISIBLE;
        if(host != null && host.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) host.getLayoutParams();
            lp.bottomMargin = UiStyle.dp(getActivity(), 20) + bottomInsetPx;
            host.setLayoutParams(lp);
        }
        View fab = getView().findViewById(R.id.button_floating_action);
        if(fab != null && fab.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) fab.getLayoutParams();
            lp.bottomMargin = UiStyle.dp(getActivity(), glassVisible ? 96 : 20) + bottomInsetPx;
            fab.setLayoutParams(lp);
        }
        ListView list = getView().findViewById(R.id.listView1);
        if(list != null) {
            list.setPadding(list.getPaddingLeft(), list.getPaddingTop(),
                    list.getPaddingRight(),
                    UiStyle.dp(getActivity(), glassVisible ? 124 : 88) + bottomInsetPx);
        }
    }

    @Override
    public void onResume() {
        super.onResume();

        if(getId() == R.id.profileViewEdit) {
            if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP)
                getActivity().setTitle(getResources().getString(R.string.app_name));
            else
                getActivity().setTitle(" " + getResources().getString(R.string.app_name));

            if(((AppCompatActivity) getActivity()).getSupportActionBar() != null) {
                ((AppCompatActivity) getActivity()).getSupportActionBar().setDisplayHomeAsUpEnabled(false);
                ((AppCompatActivity) getActivity()).getSupportActionBar().setHomeButtonEnabled(false);
            }
            if(getActivity() instanceof MainActivity)
                ((MainActivity) getActivity()).refreshBackCallback();
        }

        listProfiles();
    }

    @Override
    public void onStart() {
        super.onStart();
        LocalBroadcastManager.getInstance(getActivity()).registerReceiver(receiver, filter);

        FloatingActionButton floatingActionButton = getActivity().findViewById(R.id.button_floating_action);
        if(floatingActionButton != null) {
            floatingActionButton.setImageResource(R.drawable.ic_action_new);
            UiStyle.attachPressScale(floatingActionButton);
            View main = getActivity().findViewById(R.id.layoutMain);
            if(main != null && "main-layout-large".equals(main.getTag()))
                floatingActionButton.hide();

            if(getId() == R.id.profileViewEdit) {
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
    }

    @Override
    public void onCreateOptionsMenu(Menu menu, MenuInflater inflater) {
        if(getId() == R.id.profileViewEdit)
            inflater.inflate(R.menu.main, menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == R.id.action_quick) {
            Intent intentQuick = new Intent(getActivity(), TaskerQuickActionsActivity.class);
            intentQuick.putExtra("launched-from-app", true);
            startActivity(intentQuick);
            return true;
        } else if (itemId == R.id.action_settings) {
            Intent intentSettings = new Intent(getActivity(), FragmentContainerActivity.class);
            intentSettings.putExtra("tag", "SettingsFragment");
            startActivity(intentSettings);
            return true;
        } else if (itemId == R.id.action_about) {
            DialogFragment aboutFragment = new AboutDialogFragment();
            aboutFragment.show(getFragmentManager(), "about");
            return true;
        } else {
            return super.onOptionsItemSelected(item);
        }
    }

    private String resolveActiveFilename(SharedPreferences prefCurrent) {
        String active = prefCurrent.getString("filename", "0");
        if("quick_actions".equals(active)) {
            SharedPreferences prefSaved = listener.getPrefQuickActions();
            return prefSaved.getString("original_filename", "0");
        }
        return active;
    }

    private void listProfiles() {
        if(getActivity() == null)
            return;
        final TextView helper = getActivity().findViewById(R.id.textView1);
        final ListView listView = getActivity().findViewById(R.id.listView1);
        if(helper == null || listView == null)
            return;

        final String[][] profileList = U.listProfiles(getActivity());

        if(profileList == null) {
            TextView empty = getActivity().findViewById(R.id.empty);
            if(empty != null) {
                empty.setText(getResources().getString(R.string.no_profiles_found));
                empty.setBackgroundResource(R.drawable.card_background);
                listView.setEmptyView(empty);
            }
            listView.setAdapter(null);

            if(listener.isDebugModeEnabled(false)) {
                helper.setText(R.string.debug_mode_enabled);
                helper.setTextColor(Color.WHITE);
                helper.setBackground(UiStyle.roundBg(getActivity(), 0xFFB3261E, 18f, 0));
            } else {
                helper.setText(" ");
                helper.setBackgroundColor(Color.TRANSPARENT);
            }
        } else {
            final int numOfFiles = profileList[1].length;
            SharedPreferences prefCurrent = listener.getPrefCurrent();
            String activeFilename = resolveActiveFilename(prefCurrent);

            ArrayList<String> arrayList = new ArrayList<>(numOfFiles);
            arrayList.addAll(Arrays.asList(profileList[1]));

            final ProfileListAdapter adapter = new ProfileListAdapter(
                    getActivity(), arrayList, profileList[0], activeFilename);

            listView.setAdapter(adapter);
            listView.setClickable(true);
            listView.setOnItemClickListener((arg0, arg1, position, arg3) -> {
                listener.viewProfile(profileList[0][position]);
                SharedPreferences cur = listener.getPrefCurrent();
                String actFile = resolveActiveFilename(cur);
                for(int i = 0; i < numOfFiles; i++) {
                    listView.setItemChecked(i, profileList[0][i].equals(actFile));
                }
                initHelperText(listener.getHelperText(), cur);
            });

            listView.setLongClickable(true);
            listView.setOnItemLongClickListener((arg0, arg1, position, arg3) -> {
                listener.editProfile(profileList[0][position]);
                SharedPreferences cur = listener.getPrefCurrent();
                String actFile = resolveActiveFilename(cur);
                for(int i = 0; i < numOfFiles; i++) {
                    listView.setItemChecked(i, profileList[0][i].equals(actFile));
                }
                initHelperText(listener.getHelperText(), cur);
                return true;
            });

            listView.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
            for(int i = 0; i < numOfFiles; i++) {
                listView.setItemChecked(i, profileList[0][i].equals(activeFilename));
            }
            listView.scheduleLayoutAnimation();
            initHelperText(helper, prefCurrent);
        }

        // Preserve 10-tap debug mode toggle on helper banner
        helper.setOnClickListener(v -> {
            if(listener.isDebugModeEnabled(true)) {
                if(profileList == null)
                    helper.setText(R.string.debug_mode_enabled);
                else
                    helper.setText(R.string.profile_helper_text_debug);
                helper.setTextColor(Color.WHITE);
                helper.setBackground(UiStyle.roundBg(getActivity(), 0xFFB3261E, 18f, 0));
            } else {
                if(profileList == null) {
                    helper.setText(" ");
                    helper.setBackgroundColor(Color.TRANSPARENT);
                } else {
                    initHelperText(helper, listener.getPrefCurrent());
                }
            }
        });

        helper.setOnLongClickListener(v -> {
            if(listener.isDebugModeEnabled(false)) {
                Intent intent = new Intent(getActivity(), DebugModeActivity.class);
                startActivity(intent);
            }
            return false;
        });
    }

    private void initHelperText(TextView helper, SharedPreferences prefCurrent) {
        if(helper == null || getActivity() == null)
            return;
        if(listener.isDebugModeEnabled(false)) {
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
