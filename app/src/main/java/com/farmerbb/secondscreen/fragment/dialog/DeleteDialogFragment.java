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

// Delete-profile confirmation.
// kabu.30: rendered as a modern bottom sheet (ModernDialogs) instead of a legacy AlertDialog.
public final class DeleteDialogFragment extends DialogFragment {

    public interface Listener {
        void onDeleteDialogPositiveClick(DialogFragment dialog);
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
        return ModernDialogs.message(getActivity(), R.drawable.ic_close_modern,
                getString(R.string.dialog_delete_button_title),
                getString(R.string.dialog_are_you_sure),
                getString(R.string.action_delete), () -> listener.onDeleteDialogPositiveClick(this),
                getString(R.string.action_cancel), null, true);
    }
}
