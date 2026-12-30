package com.qin.gestures;

import android.content.Intent;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import java.util.Locale;

/**
 * Quick Settings tile displaying live shared WE826 + Qin F22 data usage.
 * Tapping forces an immediate two-way sync when on Wi-Fi, or refreshes local readout.
 */
public final class QuotaTileService extends TileService {
    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        Tile tile = getQsTile();
        if (tile != null) {
            tile.setSubtitle("Syncing…");
            tile.updateTile();
        }
        DataQuotaManager.syncNow(this, true, (ok, msg) -> {
            updateTile();
            if (!ok && "Needs Usage Access".equals(msg)) {
                Intent i = new Intent(this, MainActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivityAndCollapse(i);
            }
        });
    }

    private void updateTile() {
        Tile tile = getQsTile();
        if (tile == null) return;

        DataQuotaManager.Snapshot s = DataQuotaManager.getSnapshot(this);
        if (DataQuotaManager.isSyncing()) {
            tile.setLabel("Data Quota");
            tile.setSubtitle("Syncing…");
            tile.setState(Tile.STATE_ACTIVE);
            tile.updateTile();
            return;
        }

        if (s.hasRouterData) {
            tile.setLabel(DataQuotaManager.fmtBytesShort(s.remainingBytes) + " left");
            tile.setSubtitle(String.format(Locale.US, "%s/%s (%.0f%%)",
                    DataQuotaManager.fmtBytesShort(s.combinedBytes),
                    DataQuotaManager.fmtBytesShort(s.quotaBytes),
                    s.pct));
            tile.setState(s.pct >= 90.0 ? Tile.STATE_UNAVAILABLE : Tile.STATE_ACTIVE);
        } else {
            tile.setLabel("100 GB Data");
            tile.setSubtitle(s.lastError.isEmpty() ? "Tap to sync" : s.lastError);
            tile.setState(Tile.STATE_INACTIVE);
        }
        tile.updateTile();
    }
}
