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

import android.app.Dialog;
import android.app.DialogFragment;
import android.os.Bundle;

import com.farmerbb.secondscreen.R;
import com.farmerbb.secondscreen.ui.ModernDialogs;

// This dialog is shown only once when QuickActionsActivity is run for the first time.
// kabu.30: rendered as a modern bottom sheet (ModernDialogs) instead of a legacy AlertDialog.
public final class QuickActionsDialogFragment extends DialogFragment {

    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        return ModernDialogs.message(getActivity(), R.drawable.ic_bolt_modern,
                getResources().getStringArray(R.array.pref_notification_action_list)[1],
                getString(R.string.quick_actions_message),
                getString(R.string.action_close), null, null, null);
    }
}
