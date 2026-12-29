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

// Shown when loading a profile for the first time.
// kabu.30: rendered as a modern bottom sheet (ModernDialogs) instead of a legacy AlertDialog.
public final class FirstLoadDialogFragment extends DialogFragment {

    public interface Listener {
        void onFirstLoadPositiveClick(DialogFragment dialog, String filename, boolean isChecked);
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
        return ModernDialogs.messageWithCheckbox(getActivity(), R.drawable.ic_tv_modern,
                getString(R.string.dialog_load_profile),
                getString(R.string.dialog_first_load),
                getString(R.string.dont_show_again), false,
                getString(R.string.action_ok),
                checked -> listener.onFirstLoadPositiveClick(this,
                        getArguments() != null ? getArguments().getString("filename") : null,
                        checked),
                getString(R.string.action_cancel), null);
    }
}
