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
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;

import com.farmerbb.secondscreen.R;
import com.farmerbb.secondscreen.ui.ModernDialogs;

// This is the warning message shown when SecondScreen is run for the first time.  The user must
// accept the terms in this dialog before they can proceed any further in the app.  If the user
// declines the terms, they are offered to uninstall the app via the standard system dialog.
// kabu.30: rendered as a modern bottom sheet (ModernDialogs) instead of a legacy AlertDialog.
public final class FirstRunDialogFragment extends DialogFragment {

    public interface Listener {
        void onFirstRunDialogPositiveClick();
        void onFirstRunDialogNegativeClick();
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

    private int secondsLeft = 5;
    private boolean isStarted = false;

    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        setCancelable(false);
        return ModernDialogs.message(getActivity(), R.drawable.ic_info_modern,
                getString(R.string.welcome),
                getString(R.string.first_run),
                getString(R.string.accept), () -> listener.onFirstRunDialogPositiveClick(),
                getString(R.string.decline), () -> listener.onFirstRunDialogNegativeClick());
    }

    @Override
    public void onStart() {
        super.onStart();
        isStarted = true;
        startCountdown();
    }

    @Override
    public void onStop() {
        isStarted = false;
        super.onStop();
    }

    private void startCountdown() {
        if (!isStarted)
            return;
        Button button = ModernDialogs.positiveButton(getDialog());
        if (button == null) {
            new Handler(Looper.getMainLooper()).postDelayed(this::startCountdown, 100);
            return;
        }
        if (secondsLeft == 0) {
            button.setEnabled(true);
            button.setAlpha(1f);
            button.setText(getString(R.string.accept));
            return;
        }
        button.setEnabled(false);
        button.setAlpha(0.55f);
        button.setText(getString(R.string.accept_alt, secondsLeft));
        secondsLeft--;
        new Handler(Looper.getMainLooper()).postDelayed(this::startCountdown, 1000);
    }
}
