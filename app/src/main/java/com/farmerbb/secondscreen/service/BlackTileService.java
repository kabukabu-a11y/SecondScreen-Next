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

package com.farmerbb.secondscreen.service;

import android.annotation.TargetApi;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import com.farmerbb.secondscreen.R;
import com.farmerbb.secondscreen.util.ForkFeatures;

// Quick Settings tile that toggles black mode (built-in panel power).
@TargetApi(Build.VERSION_CODES.N)
public final class BlackTileService extends TileService {

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        if (!ForkFeatures.blackModeSupported()
                && !ForkFeatures.blackModeNeedsRestore(this)) {
            updateTile();
            return;
        }
        // Toggle asynchronously; the tile state is refreshed afterwards via
        // TileService.requestListeningState in ForkFeatures.
        ForkFeatures.toggleBlackModeAsync(this);
    }

    private void updateTile() {
        Tile tile = getQsTile();
        if (tile == null)
            return;
        tile.setLabel(getString(R.string.fork_black_tile));
        boolean needsRestore = ForkFeatures.blackModeNeedsRestore(this);
        if (!ForkFeatures.blackModeSupported() && !needsRestore)
            tile.setState(Tile.STATE_UNAVAILABLE);
        else if (needsRestore)
            // Includes the stuck state (pending/doze markers, cable already
            // unplugged): tapping restores the panel.
            tile.setState(Tile.STATE_ACTIVE);
        else
            tile.setState(Tile.STATE_INACTIVE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            tile.setSubtitle(getString(needsRestore
                    ? R.string.fork_tv_action_black_off
                    : R.string.fork_tv_action_black_on));
        tile.updateTile();
    }
}
