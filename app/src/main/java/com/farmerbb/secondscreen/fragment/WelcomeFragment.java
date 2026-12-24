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

import android.annotation.TargetApi;
import android.app.DialogFragment;
import android.app.Fragment;
import android.os.Build;
import android.os.Bundle;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import androidx.appcompat.app.AppCompatActivity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import com.farmerbb.secondscreen.R;
import com.farmerbb.secondscreen.activity.MainActivity;
import com.farmerbb.secondscreen.fragment.dialog.NewProfileDialogFragment;
import com.farmerbb.secondscreen.ui.UiStyle;

// Fragment launched as part of MainActivity (shown on first start or in the right
// pane of large dual-pane devices when no profile is selected).
public final class WelcomeFragment extends Fragment {

    private int lastBottomInset = 0;

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        if(getArguments().getBoolean("show-welcome-message", true))
            return inflater.inflate(R.layout.fragment_welcome, container, false);
        else
            return inflater.inflate(R.layout.fragment_welcome_alt, container, false);
    }

    @TargetApi(Build.VERSION_CODES.LOLLIPOP)
    @Override
    public void onActivityCreated(Bundle savedInstanceState) {
        super.onActivityCreated(savedInstanceState);

        // Set values
        setRetainInstance(true);
        setHasOptionsMenu(false);

        // Animate elevation change
        if(getActivity().findViewById(R.id.layoutMain).getTag().equals("main-layout-large")
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            LinearLayout profileViewEdit = getActivity().findViewById(R.id.profileViewEdit);
            LinearLayout profileList = getActivity().findViewById(R.id.profileList);

            if(getArguments().getBoolean("show-welcome-message", true)) {
                profileList.animate().z(0f);
                profileViewEdit.animate().z(getResources().getDimensionPixelSize(R.dimen.profile_view_edit_elevation));
            } else {
                profileViewEdit.animate().z(0f);
                profileList.animate().z(getResources().getDimensionPixelSize(R.dimen.profile_list_elevation));
            }
        }
    }

    @Override
    public void onStart() {
        super.onStart();

        // Change window title
        if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP)
            getActivity().setTitle(getResources().getString(R.string.app_name));
        else
            getActivity().setTitle(" " + getResources().getString(R.string.app_name));

        // Don't show the Up button in the action bar, and disable the button
        if(((AppCompatActivity) getActivity()).getSupportActionBar() != null) {
            ((AppCompatActivity) getActivity()).getSupportActionBar().setDisplayHomeAsUpEnabled(false);
            ((AppCompatActivity) getActivity()).getSupportActionBar().setHomeButtonEnabled(false);
        }
        if(getActivity() instanceof MainActivity)
            ((MainActivity) getActivity()).refreshBackCallback();

        View card = getActivity().findViewById(R.id.welcomeCard);
        if(card != null)
            UiStyle.animateCardEnter(card, 0);

        // Floating action button
        FloatingActionButton floatingActionButton = getActivity().findViewById(R.id.button_floating_action_welcome);
        if(floatingActionButton != null) {
            floatingActionButton.setImageResource(R.drawable.ic_action_new);
            floatingActionButton.setFocusable(true);
            UiStyle.attachPressScale(floatingActionButton);
            UiStyle.attachFocusScale(floatingActionButton);
            floatingActionButton.setOnClickListener(v -> {
                DialogFragment newProfileFragment = new NewProfileDialogFragment();
                newProfileFragment.show(getFragmentManager(), "new");
            });
        }
        if(getActivity() instanceof MainActivity)
            lastBottomInset = ((MainActivity) getActivity()).getLastBottomInset();
        applyBottomInset(lastBottomInset);
    }

    public void applyBottomInset(int bottomInsetPx) {
        lastBottomInset = bottomInsetPx;
        if(getView() == null || getActivity() == null)
            return;
        View fab = getView().findViewById(R.id.button_floating_action_welcome);
        if(fab != null && fab.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) fab.getLayoutParams();
            lp.bottomMargin = UiStyle.dp(getActivity(), 102) + bottomInsetPx;
            fab.setLayoutParams(lp);
        }
        View card = getView().findViewById(R.id.welcomeCard);
        if(card != null && card.getLayoutParams() instanceof FrameLayout.LayoutParams) {
            FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) card.getLayoutParams();
            lp.bottomMargin = UiStyle.dp(getActivity(), 64) + bottomInsetPx;
            card.setLayoutParams(lp);
        }
    }
}
