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
import android.content.Context;
import android.preference.EditTextPreference;
import android.util.AttributeSet;

// kabu.30: EditTextPreference that opens the modern bottom sheet instead
// of the legacy framework text dialog. Persistence, summaries and
// change listeners behave exactly like the framework class.
public class ModernEditTextPreference extends EditTextPreference {

    public ModernEditTextPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public ModernEditTextPreference(Context context) {
        super(context);
    }

    public boolean applyText(String text) {
        if (!callChangeListener(text))
            return false;
        setText(text);
        return true;
    }

    @Override
    protected void onClick() {
        Context context = getContext();
        if (context instanceof Activity
                && ModernDialogs.handlePreference((Activity) context, this))
            return;
        super.onClick();
    }
}
