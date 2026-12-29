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

package com.farmerbb.secondscreen.fragment.dialog;

import android.app.Activity;
import android.app.Dialog;
import android.app.DialogFragment;
import android.os.Bundle;

import com.farmerbb.secondscreen.R;
import com.farmerbb.secondscreen.ui.ModernDialogs;

// UI-refresh warning when saving a profile.
// kabu.30: rendered as a modern bottom sheet (ModernDialogs) instead of a legacy AlertDialog.
public final class UiRefreshDialogFragment extends DialogFragment {

    public interface Listener {
        void onUiRefreshDialogPositiveClick(String filename, boolean isEdit, boolean returnToList);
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
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        return ModernDialogs.message(getActivity(), R.drawable.ic_reset_modern,
                getString(R.string.pref_title_ui_refresh),
                getString(R.string.dialog_ui_refresh),
                getString(R.string.action_save), () ->
                        listener.onUiRefreshDialogPositiveClick(
                                getArguments() != null ? getArguments().getString("filename") : null,
                                getArguments() != null && getArguments().getBoolean("is-edit"),
                                getArguments() != null && getArguments().getBoolean("return-to-list")),
                getString(R.string.action_cancel), null);
    }
}
