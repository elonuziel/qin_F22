package com.qin.gestures;

import android.Manifest;
import android.app.AppOpsManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.usage.NetworkStats;
import android.app.usage.NetworkStatsManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.service.quicksettings.TileService;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Calendar;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Two-way shared 100 GB cellular quota sync with the WE826-T2 OpenWrt router.
 *
 * Counts ONLY mobile/cellular interfaces (ConnectivityManager.TYPE_MOBILE) on the
 * phone so metered Wi-Fi traffic through the WE826 is never double-counted.
 */
public final class DataQuotaManager {
    public static final String CHANNEL_ID = "sim_quota_alerts";
    public static final int NOTIF_ID = 4762;
    public static final long AUTO_SYNC_INTERVAL_MS = 30L * 60L * 1000L;
    private static final int CONNECT_TIMEOUT_MS = 3500;
    private static final int READ_TIMEOUT_MS = 4000;
    private static final int[] ALERT_TIERS = {75, 90, 95};

    private static final AtomicBoolean sSyncing = new AtomicBoolean(false);
    private static final Handler sMain = new Handler(Looper.getMainLooper());
    private static volatile CellQueryRequester sCellRequester;
    private static volatile CountDownLatch sCellLatch;

    public interface CellQueryRequester {
        void requestCellStats(String cycleStart);
    }

    public interface Callback {
        void onComplete(boolean ok, String message);
    }

    public static final class CycleWindow {
        public final long startMs;
        public final String startDate; // YYYY-MM-DD

        public CycleWindow(long startMs, String startDate) {
            this.startMs = startMs;
            this.startDate = startDate;
        }
    }

    public static final class Snapshot {
        public final boolean hasRouterData;
        public final long routerBytes;
        public final long phoneBytes;
        public final long phoneRx;
        public final long phoneTx;
        public final long offsetBytes;
        public final long quotaBytes;
        public final long combinedBytes;
        public final long remainingBytes;
        public final long safePaceBytes;
        public final long avgPaceBytes;
        public final double pct;
        public final int daysLeft;
        public final int daysElapsed;
        public final int resetDay;
        public final String cycleStart;
        public final String nextReset;
        public final long lastSyncMs;
        public final String lastError;
        public final String cellSource;

        Snapshot(SharedPreferences sp) {
            this.hasRouterData = sp.getBoolean(Prefs.KEY_QUOTA_HAS_DATA, false);
            this.routerBytes = sp.getLong(Prefs.KEY_QUOTA_ROUTER_BYTES, 0L);
            this.phoneBytes = sp.getLong(Prefs.KEY_QUOTA_PHONE_BYTES, 0L);
            this.phoneRx = sp.getLong(Prefs.KEY_QUOTA_PHONE_RX, 0L);
            this.phoneTx = sp.getLong(Prefs.KEY_QUOTA_PHONE_TX, 0L);
            this.offsetBytes = sp.getLong(Prefs.KEY_QUOTA_OFFSET_BYTES, 0L);
            this.quotaBytes = Math.max(1L, sp.getLong(Prefs.KEY_QUOTA_BYTES, Prefs.DEFAULT_QUOTA_BYTES));
            this.combinedBytes = sp.getLong(Prefs.KEY_QUOTA_COMBINED_BYTES, 0L);
            this.remainingBytes = sp.getLong(Prefs.KEY_QUOTA_REMAINING_BYTES, this.quotaBytes);
            this.safePaceBytes = sp.getLong(Prefs.KEY_QUOTA_SAFE_PACE_BYTES, 0L);
            this.avgPaceBytes = sp.getLong(Prefs.KEY_QUOTA_AVG_PACE_BYTES, 0L);
            this.pct = Double.longBitsToDouble(sp.getLong(Prefs.KEY_QUOTA_PCT_BITS, Double.doubleToLongBits(0.0)));
            this.daysLeft = sp.getInt(Prefs.KEY_QUOTA_DAYS_LEFT, 0);
            this.daysElapsed = sp.getInt(Prefs.KEY_QUOTA_DAYS_ELAPSED, 1);
            this.resetDay = sp.getInt(Prefs.KEY_QUOTA_RESET_DAY, Prefs.DEFAULT_QUOTA_RESET_DAY);
            this.cycleStart = sp.getString(Prefs.KEY_QUOTA_CYCLE_START, "");
            this.nextReset = sp.getString(Prefs.KEY_QUOTA_NEXT_RESET, "");
            this.lastSyncMs = sp.getLong(Prefs.KEY_QUOTA_LAST_SYNC_MS, 0L);
            this.lastError = sp.getString(Prefs.KEY_QUOTA_LAST_ERROR, "");
            this.cellSource = sp.getString(Prefs.KEY_QUOTA_CELL_SOURCE, "");
        }
    }

    public static void setCellQueryRequester(CellQueryRequester requester) {
        sCellRequester = requester;
    }

    public static void onDaemonCellStats(Context ctx, String cycle, long rx, long tx) {
        Prefs.get(ctx).edit()
                .putString(Prefs.KEY_QUOTA_DAEMON_CELL_CYCLE, cycle)
                .putLong(Prefs.KEY_QUOTA_DAEMON_CELL_RX, Math.max(0L, rx))
                .putLong(Prefs.KEY_QUOTA_DAEMON_CELL_TX, Math.max(0L, tx))
                .apply();
        CountDownLatch latch = sCellLatch;
        if (latch != null) latch.countDown();
    }

    private DataQuotaManager() {}

    public static Snapshot getSnapshot(Context ctx) {
        return new Snapshot(Prefs.get(ctx));
    }

    public static boolean isSyncing() {
        return sSyncing.get();
    }

    public static boolean hasUsageAccess(Context ctx) {
        try {
            AppOpsManager aom = ctx.getSystemService(AppOpsManager.class);
            if (aom == null) return false;
            int mode = aom.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(), ctx.getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (Throwable t) {
            return false;
        }
    }

    public static boolean isOnWifi(Context ctx) {
        try {
            ConnectivityManager cm = ctx.getSystemService(ConnectivityManager.class);
            if (cm == null) return false;
            Network n = cm.getActiveNetwork();
            if (n == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(n);
            return caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        } catch (Throwable t) {
            return false;
        }
    }

    public static CycleWindow currentCycle(int resetDay) {
        int rd = Math.max(1, Math.min(28, resetDay));
        Calendar now = Calendar.getInstance();
        Calendar start = Calendar.getInstance();
        start.set(Calendar.HOUR_OF_DAY, 0);
        start.set(Calendar.MINUTE, 0);
        start.set(Calendar.SECOND, 0);
        start.set(Calendar.MILLISECOND, 0);
        if (now.get(Calendar.DAY_OF_MONTH) < rd) {
            start.add(Calendar.MONTH, -1);
        }
        start.set(Calendar.DAY_OF_MONTH, rd);
        String iso = String.format(Locale.US, "%04d-%02d-%02d",
                start.get(Calendar.YEAR),
                start.get(Calendar.MONTH) + 1,
                start.get(Calendar.DAY_OF_MONTH));
        return new CycleWindow(start.getTimeInMillis(), iso);
    }

    /**
     * Reads cellular-only RX/TX bytes for the current billing cycle.
     * Explicitly excludes TYPE_WIFI so metered Wi-Fi via the WE826 is never double-counted.
     */
    @SuppressWarnings("deprecation")
    public static long[] readMobileUsage(Context ctx, long cycleStartMs) {
        long nowMs = System.currentTimeMillis();
        if (nowMs <= cycleStartMs) return new long[]{0L, 0L};
        NetworkStatsManager nsm = ctx.getSystemService(NetworkStatsManager.class);
        if (nsm == null) return null;
        try {
            NetworkStats.Bucket bucket = nsm.querySummaryForDevice(
                    ConnectivityManager.TYPE_MOBILE, null, cycleStartMs, nowMs);
            if (bucket == null) return new long[]{0L, 0L};
            long rx = Math.max(0L, bucket.getRxBytes());
            long tx = Math.max(0L, bucket.getTxBytes());
            return new long[]{rx, tx};
        } catch (Throwable t) {
            return null;
        }
    }

    public static void syncNow(Context ctx, final boolean force, final Callback cb) {
        final Context app = ctx.getApplicationContext();
        if (!Prefs.isQuotaEnabled(app) && !force) {
            finish(cb, false, "Sync disabled");
            return;
        }
        SharedPreferences sp = Prefs.get(app);
        long lastSync = sp.getLong(Prefs.KEY_QUOTA_LAST_SYNC_MS, 0L);
        long now = System.currentTimeMillis();
        if (!force && (now - lastSync) < AUTO_SYNC_INTERVAL_MS && lastSync > 0L) {
            finish(cb, false, "Recently synced");
            return;
        }
        if (!sSyncing.compareAndSet(false, true)) {
            finish(cb, false, "Sync already running");
            return;
        }
        requestTileRefresh(app);

        Thread t = new Thread(() -> {
            boolean ok = false;
            String msg;
            try {
                int resetDay = sp.getInt(Prefs.KEY_QUOTA_RESET_DAY, Prefs.DEFAULT_QUOTA_RESET_DAY);
                CycleWindow cyc = currentCycle(resetDay);

                // Refresh persistent /proc/net/dev cellular counter from root daemon
                // (works around DumberOS BpfNetMaps swapActiveStatsMap EINVAL returning 0 MB)
                CellQueryRequester req = sCellRequester;
                if (req != null && Prefs.daemonConnected) {
                    CountDownLatch latch = new CountDownLatch(1);
                    sCellLatch = latch;
                    try {
                        req.requestCellStats(cyc.startDate);
                        latch.await(1500L, TimeUnit.MILLISECONDS);
                    } catch (InterruptedException ignored) {
                    } finally {
                        sCellLatch = null;
                    }
                }

                long[] mobile = null;
                String cellSource = "";
                if (hasUsageAccess(app)) {
                    long[] ns = readMobileUsage(app, cyc.startMs);
                    if (ns != null && (ns[0] + ns[1]) > 0L) {
                        mobile = ns;
                        cellSource = "netstats";
                    }
                }
                if (mobile == null) {
                    String dc = sp.getString(Prefs.KEY_QUOTA_DAEMON_CELL_CYCLE, "");
                    if (cyc.startDate.equals(dc)) {
                        mobile = new long[]{
                                Math.max(0L, sp.getLong(Prefs.KEY_QUOTA_DAEMON_CELL_RX, 0L)),
                                Math.max(0L, sp.getLong(Prefs.KEY_QUOTA_DAEMON_CELL_TX, 0L))
                        };
                        cellSource = "kernel";
                    }
                }
                if (mobile == null && hasUsageAccess(app)) {
                    mobile = readMobileUsage(app, cyc.startMs);
                    if (mobile != null) cellSource = "netstats";
                }
                if (mobile != null) {
                    sp.edit()
                            .putLong(Prefs.KEY_QUOTA_PHONE_RX, mobile[0])
                            .putLong(Prefs.KEY_QUOTA_PHONE_TX, mobile[1])
                            .putLong(Prefs.KEY_QUOTA_PHONE_BYTES, mobile[0] + mobile[1])
                            .putString(Prefs.KEY_QUOTA_CELL_SOURCE, cellSource)
                            .apply();
                }

                if (!isOnWifi(app)) {
                    msg = "Not on Wi-Fi";
                    sp.edit().putString(Prefs.KEY_QUOTA_LAST_ERROR, msg).apply();
                    return;
                }
                if (mobile == null) {
                    msg = "Waiting for cell stats";
                    sp.edit().putString(Prefs.KEY_QUOTA_LAST_ERROR, msg).apply();
                    return;
                }

                String urlStr = Prefs.getQuotaRouterUrl(app).trim();
                if (!urlStr.startsWith("http://") && !urlStr.startsWith("https://")) {
                    msg = "Invalid router URL";
                    sp.edit().putString(Prefs.KEY_QUOTA_LAST_ERROR, msg).apply();
                    return;
                }

                JSONObject payload = new JSONObject();
                payload.put("rx", mobile[0]);
                payload.put("tx", mobile[1]);
                payload.put("ts", System.currentTimeMillis() / 1000L);
                payload.put("cycle", cyc.startDate);
                payload.put("device", "qin-f22");

                String token = Prefs.getQuotaToken(app).trim();
                String respText = postJson(urlStr, payload.toString(), token);
                JSONObject resp = new JSONObject(respText);
                if (!resp.optBoolean("ok", false)) {
                    msg = resp.optString("error", "Router returned error");
                    sp.edit().putString(Prefs.KEY_QUOTA_LAST_ERROR, msg).apply();
                    return;
                }

                long routerBytes = Math.max(0L, resp.optLong("router_bytes", 0L));
                long phoneBytes = Math.max(0L, resp.optLong("phone_bytes", mobile[0] + mobile[1]));
                long offsetBytes = resp.optLong("offset_bytes", 0L);
                long quotaBytes = Math.max(1L, resp.optLong("quota_bytes", Prefs.DEFAULT_QUOTA_BYTES));
                long combinedBytes = Math.max(0L, resp.optLong("combined_bytes", routerBytes + phoneBytes + offsetBytes));
                long remainingBytes = Math.max(0L, resp.optLong("remaining_bytes", quotaBytes - combinedBytes));
                long safePaceBytes = Math.max(0L, resp.optLong("safe_pace_bytes", 0L));
                long avgPaceBytes = Math.max(0L, resp.optLong("avg_pace_bytes", 0L));
                double pct = resp.optDouble("pct", (combinedBytes * 100.0) / quotaBytes);
                int daysLeft = resp.optInt("days_left", 0);
                int daysElapsed = Math.max(1, resp.optInt("days_elapsed", 1));
                int newResetDay = resp.optInt("reset_day", resetDay);
                String cycleStart = resp.optString("cycle_start", cyc.startDate);
                String nextReset = resp.optString("next_reset", "");

                sp.edit()
                        .putBoolean(Prefs.KEY_QUOTA_HAS_DATA, true)
                        .putLong(Prefs.KEY_QUOTA_ROUTER_BYTES, routerBytes)
                        .putLong(Prefs.KEY_QUOTA_PHONE_RX, mobile[0])
                        .putLong(Prefs.KEY_QUOTA_PHONE_TX, mobile[1])
                        .putLong(Prefs.KEY_QUOTA_PHONE_BYTES, phoneBytes)
                        .putLong(Prefs.KEY_QUOTA_OFFSET_BYTES, offsetBytes)
                        .putLong(Prefs.KEY_QUOTA_BYTES, quotaBytes)
                        .putLong(Prefs.KEY_QUOTA_COMBINED_BYTES, combinedBytes)
                        .putLong(Prefs.KEY_QUOTA_REMAINING_BYTES, remainingBytes)
                        .putLong(Prefs.KEY_QUOTA_SAFE_PACE_BYTES, safePaceBytes)
                        .putLong(Prefs.KEY_QUOTA_AVG_PACE_BYTES, avgPaceBytes)
                        .putLong(Prefs.KEY_QUOTA_PCT_BITS, Double.doubleToLongBits(pct))
                        .putInt(Prefs.KEY_QUOTA_DAYS_LEFT, daysLeft)
                        .putInt(Prefs.KEY_QUOTA_DAYS_ELAPSED, daysElapsed)
                        .putInt(Prefs.KEY_QUOTA_RESET_DAY, newResetDay)
                        .putString(Prefs.KEY_QUOTA_CYCLE_START, cycleStart)
                        .putString(Prefs.KEY_QUOTA_NEXT_RESET, nextReset)
                        .putLong(Prefs.KEY_QUOTA_LAST_SYNC_MS, System.currentTimeMillis())
                        .putString(Prefs.KEY_QUOTA_LAST_ERROR, "")
                        .apply();

                maybeNotifyThreshold(app, sp, cycleStart, pct, quotaBytes, remainingBytes,
                        routerBytes, phoneBytes, safePaceBytes, nextReset);

                ok = true;
                msg = String.format(Locale.US, "Synced: %s / %s (%.1f%%)",
                        fmtBytes(combinedBytes), fmtBytes(quotaBytes), pct);
            } catch (Throwable ex) {
                msg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
                if (msg.length() > 80) msg = msg.substring(0, 80);
                sp.edit().putString(Prefs.KEY_QUOTA_LAST_ERROR, msg).apply();
            } finally {
                sSyncing.set(false);
                requestTileRefresh(app);
            }
            finish(cb, ok, msg);
        }, "QinQuotaSync");
        t.setDaemon(true);
        t.start();
    }

    private static String postJson(String urlStr, String jsonBody, String token) throws Exception {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setUseCaches(false);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            if (token != null && !token.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + token);
            }
            byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
            }
            int code = conn.getResponseCode();
            InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String body = readAll(is);
            if (code == 401) throw new RuntimeException("Unauthorized (check token)");
            if (code == 403) throw new RuntimeException("Router rejected non-LAN request");
            if (code < 200 || code >= 300) throw new RuntimeException("HTTP " + code);
            return body;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String readAll(InputStream is) throws Exception {
        if (is == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line);
            }
        }
        return sb.toString();
    }

    private static void maybeNotifyThreshold(
            Context ctx, SharedPreferences sp, String cycleStart, double pct,
            long quotaBytes, long remainingBytes, long routerBytes, long phoneBytes,
            long safePaceBytes, String nextReset) {
        if (!Prefs.isQuotaNotifEnabled(ctx)) return;
        if (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }

        String lastCycle = sp.getString(Prefs.KEY_QUOTA_LAST_NOTIF_CYCLE, "");
        int lastTier = lastCycle.equals(cycleStart) ? sp.getInt(Prefs.KEY_QUOTA_LAST_NOTIF_TIER, 0) : 0;

        int highest = 0;
        for (int tier : ALERT_TIERS) {
            if (pct >= tier) highest = tier;
        }
        if (highest <= lastTier) return;

        NotificationManager nm = ctx.getSystemService(NotificationManager.class);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_ID, "Shared Data Quota Alerts", NotificationManager.IMPORTANCE_DEFAULT);
        ch.setDescription("Alerts when combined WE826 + Qin F22 usage crosses 75%, 90%, or 95%.");
        nm.createNotificationChannel(ch);

        Intent openIntent = new Intent(ctx, MainActivity.class);
        openIntent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(
                ctx, 0, openIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String title = String.format(Locale.US, "%d%% of %s shared data used",
                highest, fmtBytes(quotaBytes));
        String body = String.format(Locale.US,
                "%s left · Router %s · Phone %s · %s/day budget (resets %s)",
                fmtBytes(remainingBytes),
                fmtBytes(routerBytes),
                fmtBytes(phoneBytes),
                fmtBytes(safePaceBytes),
                nextReset.isEmpty() ? "soon" : nextReset);

        Notification n = new Notification.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_quota_tile)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        nm.notify(NOTIF_ID, n);

        sp.edit()
                .putString(Prefs.KEY_QUOTA_LAST_NOTIF_CYCLE, cycleStart)
                .putInt(Prefs.KEY_QUOTA_LAST_NOTIF_TIER, highest)
                .apply();
    }

    public static void requestTileRefresh(Context ctx) {
        try {
            TileService.requestListeningState(ctx, new ComponentName(ctx, QuotaTileService.class));
        } catch (Throwable ignored) {}
    }

    private static void finish(final Callback cb, final boolean ok, final String msg) {
        if (cb == null) return;
        sMain.post(() -> cb.onComplete(ok, msg));
    }

    public static String fmtBytes(long b) {
        long abs = Math.abs(b);
        if (abs >= 1_000_000_000L) {
            return String.format(Locale.US, "%.2f GB", b / 1e9);
        }
        if (abs >= 1_000_000L) {
            return String.format(Locale.US, "%.1f MB", b / 1e6);
        }
        return String.format(Locale.US, "%.0f KB", b / 1e3);
    }

    public static String fmtBytesShort(long b) {
        long abs = Math.abs(b);
        if (abs >= 1_000_000_000L) {
            return String.format(Locale.US, "%.1fG", b / 1e9);
        }
        if (abs >= 1_000_000L) {
            return String.format(Locale.US, "%.0fM", b / 1e6);
        }
        return String.format(Locale.US, "%.0fK", b / 1e3);
    }

    public static String fmtSignedBytes(long b) {
        return (b >= 0L ? "+" : "-") + fmtBytes(Math.abs(b));
    }

    public static String fmtAgo(long tsMs) {
        if (tsMs <= 0L) return "never";
        long diffSec = Math.max(0L, (System.currentTimeMillis() - tsMs) / 1000L);
        if (diffSec < 60L) return "just now";
        if (diffSec < 3600L) return (diffSec / 60L) + "m ago";
        if (diffSec < 86400L) return (diffSec / 3600L) + "h ago";
        return (diffSec / 86400L) + "d ago";
    }
}
