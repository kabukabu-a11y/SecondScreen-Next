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

package com.farmerbb.secondscreen.fragment;

import android.app.Activity;
import android.app.Fragment;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.farmerbb.secondscreen.BuildConfig;
import com.farmerbb.secondscreen.R;
import com.farmerbb.secondscreen.ui.UiStyle;

// Modern Information / About tab hosted inside MainActivity's shared navigation flow.
// Shows fork release link, upstream farmerbb/SecondScreen link, credits, and OSS licenses.
public final class AboutFragment extends Fragment {

    private int lastBottomInset = 0;

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_about_modern, container, false);
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        Activity act = getActivity();
        if (act == null)
            return;

        ScrollView scroll = view.findViewById(R.id.aboutScroll);
        if (UiStyle.isLargeScreen(act) && scroll != null) {
            FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                    UiStyle.dp(act, 840), ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER_HORIZONTAL);
            scroll.setLayoutParams(slp);
        }

        TextView versionBadge = view.findViewById(R.id.aboutVersionBadge);
        if (versionBadge != null) {
            versionBadge.setText(getString(R.string.ui_about_version_fmt,
                    BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE));
        }

        boolean tvUi = UiStyle.isTvUi(act);
        UiStyle.Palette pal = UiStyle.palette(act);
        View latestRow = view.findViewById(R.id.aboutLatestLinkRow);
        if (latestRow != null) {
            latestRow.setBackground(UiStyle.focusableCardBg(act, pal, pal.cardAlt, 16f,
                    UiStyle.alpha(pal.outline, 60)));
            UiStyle.attachPressScale(latestRow);
            UiStyle.attachFocusScale(latestRow);
            latestRow.setOnClickListener(v -> openUrl(act, getString(R.string.ui_about_latest_release_url)));
        }

        View upstreamRow = view.findViewById(R.id.aboutUpstreamLinkRow);
        if (upstreamRow != null) {
            upstreamRow.setBackground(UiStyle.focusableCardBg(act, pal, pal.cardAlt, 16f,
                    UiStyle.alpha(pal.outline, 60)));
            UiStyle.attachPressScale(upstreamRow);
            UiStyle.attachFocusScale(upstreamRow);
            upstreamRow.setOnClickListener(v -> openUrl(act, getString(R.string.ui_about_upstream_url)));
        }

        View creditsCard = view.findViewById(R.id.aboutCreditsCard);
        if (creditsCard != null) {
            creditsCard.setFocusable(true);
            creditsCard.setFocusableInTouchMode(false);
            creditsCard.setBackground(UiStyle.focusableCardBg(act, pal, pal.card, 24f,
                    UiStyle.alpha(pal.outline, 90)));
            UiStyle.attachFocusScale(creditsCard);
        }

        View ossCard = view.findViewById(R.id.aboutOssCard);
        if (ossCard != null) {
            ossCard.setFocusable(true);
            ossCard.setFocusableInTouchMode(false);
            ossCard.setBackground(UiStyle.focusableCardBg(act, pal, pal.card, 24f,
                    UiStyle.alpha(pal.outline, 90)));
            UiStyle.attachFocusScale(ossCard);
        }

        if (tvUi) {
            if (versionBadge != null)
                versionBadge.setTextSize(14f);
            if (latestRow != null)
                latestRow.setPadding(UiStyle.dp(act, 18), UiStyle.dp(act, 18),
                        UiStyle.dp(act, 18), UiStyle.dp(act, 18));
            if (upstreamRow != null)
                upstreamRow.setPadding(UiStyle.dp(act, 18), UiStyle.dp(act, 18),
                        UiStyle.dp(act, 18), UiStyle.dp(act, 18));
            if (latestRow != null)
                latestRow.post(latestRow::requestFocus);
        }

        UiStyle.animateCardEnter(view.findViewById(R.id.aboutHeroCard), 0);
        UiStyle.animateCardEnter(view.findViewById(R.id.aboutLinksCard), 1);
        UiStyle.animateCardEnter(creditsCard, 2);
        UiStyle.animateCardEnter(ossCard, 3);

        if(act instanceof com.farmerbb.secondscreen.activity.MainActivity)
            lastBottomInset = ((com.farmerbb.secondscreen.activity.MainActivity) act).getLastBottomInset();
        applyBottomInset(lastBottomInset);
    }

    public void applyBottomInset(int bottomInsetPx) {
        lastBottomInset = bottomInsetPx;
        if (getView() == null || getActivity() == null)
            return;
        View content = getView().findViewById(R.id.aboutContent);
        if (content != null) {
            content.setPadding(content.getPaddingLeft(), content.getPaddingTop(),
                    content.getPaddingRight(),
                    UiStyle.dp(getActivity(), 116) + bottomInsetPx);
        }
    }

    private void openUrl(Activity act, String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (ActivityNotFoundException ignored) {}
    }
}
