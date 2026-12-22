/* Copyright 2020 Braden Farmer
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

package com.farmerbb.secondscreen;

import android.app.Application;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.appcompat.app.AppCompatDelegate;

import com.farmerbb.secondscreen.util.ForkFeatures;
import com.farmerbb.secondscreen.util.U;

import org.lsposed.hiddenapibypass.HiddenApiBypass;

public class SecondScreenApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        
        if(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            HiddenApiBypass.addHiddenApiExemptions("");
        }

        // Fork: apply the selected theme (system / light / dark)
        SharedPreferences prefMain = U.getPrefMain(this);
        String themeMode = prefMain.getString(ForkFeatures.KEY_THEME_MODE, "system");
        if("light".equals(themeMode))
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
        else if("dark".equals(themeMode))
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
        else
            AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);

        // Fork: restore the panel if black mode was left on with no display
        ForkFeatures.restoreBlackModeIfNoDisplay(this);
        // Fork: keep the USB dongle autosuspend daemon in sync (idempotent;
        // the daemon itself survives this process dying).
        ForkFeatures.syncUsbDongleAsync(this, false);
    }
}