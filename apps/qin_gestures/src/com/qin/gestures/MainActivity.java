package com.qin.gestures;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Map;

public final class MainActivity extends Activity {
    private static final int REQ_PICK_SPEED_DIAL_CONTACT = 101;
    private static final int REQ_PICK_BINDING_CONTACT = 102;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private TextView mStatusService;
    private TextView mStatusWrite;
    private TextView mStatusDaemon;
    private TextView mStatusMagiskNote;
    private TextView mCornerMagiskNote;
    private TextView mZoomMagiskNote;
    private TextView mSysMagiskNote;
    private TextView mStatusProtected;
    private Button mRelockPolicyBtn;
    private TextView mStatusAutoZoom;
    private Button mAutoZoomDpiBtn;
    private TextView mQuotaSummary;
    private TextView mQuotaDetail;
    private TextView mQuotaMeta;
    private android.view.View mQuotaBarFill;
    private Button mQuotaSyncBtn;
    private Button mQuotaUsagePermBtn;
    private TextView mTimeoutLabel;
    private TextView mEdgeWidthLabel;
    private TextView mCornerSizeLabel;
    private TextView mHoldTimeLabel;
    private Button mCornerAssistBtn;
    private Button mSpeedScopeBtn;
    private Button mSpeedModeBtn;
    private LinearLayout mTabBar;
    private LinearLayout mEmptyStateCard;
    private LinearLayout mTabControls;
    private LinearLayout mTabApps;
    private LinearLayout mTabData;
    private LinearLayout mTabSystem;
    private LinearLayout mCardBindings;
    private LinearLayout mCardSpeedDial;
    private LinearLayout mCardCorner;
    private LinearLayout mCardRotate;
    private LinearLayout mCardEdgeBack;
    private LinearLayout mCardAppLock;
    private LinearLayout mCardAutoZoom;
    private LinearLayout mCardQuota;
    private LinearLayout mCardSysToggle;
    private LinearLayout mCardHealth;
    private Button[] mTabButtons;
    private int mActiveTab = 0;

    private TextView mHealthStatus;
    private TextView mHealthMeta;
    private Button mHealthPowerBtn;
    private Button mHealthMobBtn;
    private Button mHealthEtarBtn;

    private LinearLayout mBindingsContainer;
    private LinearLayout mSpeedDialContainer;
    private float mD;

    // Pending state for key detect / contact picker flows
    private boolean mDetectForNewBinding = false;
    private int mPendingBindingKey = 0;
    private int mPendingSpeedDialDigit = -1;

    private final Runnable mRefreshRunnable = new Runnable() {
        @Override
        public void run() {
            refreshStatus();
            mHandler.postDelayed(this, 1200);
        }
    };

    private final BroadcastReceiver mKeyDetectedReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            int kc = intent.getIntExtra(Prefs.EXTRA_KEY_CODE, KeyEvent.KEYCODE_CALL);
            if (mDetectForNewBinding) {
                mDetectForNewBinding = false;
                mPendingBindingKey = kc;
                showBindingTargetPicker(kc);
            }
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        mD = getResources().getDisplayMetrics().density;

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setFitsSystemWindows(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(14), dp(14), dp(28));
        scroll.addView(root);

        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        TextView title = makeText("F22 Toolkit", 19, true);
        title.setPadding(0, 0, 0, dp(2));
        titleCol.addView(title);
        TextView sub = makeText("v2.2 · Plug-and-play modules", 11, false);
        sub.setAlpha(0.75f);
        titleCol.addView(sub);
        headerRow.addView(titleCol, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button modBtn = makeButton("Modules", v -> showModulesDialog());
        modBtn.setTextSize(11);
        headerRow.addView(modBtn);
        headerRow.setPadding(0, 0, 0, dp(8));
        root.addView(headerRow);

        // 4-tab bar (tabs auto-hide when no modules in them are enabled)
        mTabBar = new LinearLayout(this);
        mTabBar.setOrientation(LinearLayout.HORIZONTAL);
        mTabBar.setPadding(0, 0, 0, dp(10));
        String[] tabNames = {"Controls", "Apps", "Data", "System"};
        mTabButtons = new Button[tabNames.length];
        for (int i = 0; i < tabNames.length; i++) {
            final int idx = i;
            Button tb = makeButton(tabNames[i], v -> selectTab(idx));
            tb.setTextSize(11);
            tb.setPadding(dp(2), dp(6), dp(2), dp(6));
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            tlp.setMargins(i == 0 ? 0 : dp(2), 0, i == tabNames.length - 1 ? 0 : dp(2), 0);
            mTabBar.addView(tb, tlp);
            mTabButtons[i] = tb;
        }
        root.addView(mTabBar);

        mEmptyStateCard = makeCard();
        mEmptyStateCard.addView(makeSectionTitle("No modules enabled yet"));
        TextView emptyTip = makeText(
                "Everything starts OFF on a fresh install — zero sensors, overlays, or router sync running. Pick only the modules you want.\n\nBasic features work without root. Flash the F22 Toolkit Magisk zip for full root features (marked [Needs Magisk]).",
                11, false);
        emptyTip.setAlpha(0.85f);
        emptyTip.setPadding(0, 0, 0, dp(8));
        mEmptyStateCard.addView(emptyTip);
        mEmptyStateCard.addView(makeButton("Choose modules…", v -> showModulesDialog()));
        mEmptyStateCard.addView(makeButton("Apply preset…", v -> showPresetsDialog()));
        root.addView(mEmptyStateCard);

        mTabControls = new LinearLayout(this);
        mTabControls.setOrientation(LinearLayout.VERTICAL);
        mTabApps = new LinearLayout(this);
        mTabApps.setOrientation(LinearLayout.VERTICAL);
        mTabData = new LinearLayout(this);
        mTabData.setOrientation(LinearLayout.VERTICAL);
        mTabSystem = new LinearLayout(this);
        mTabSystem.setOrientation(LinearLayout.VERTICAL);
        root.addView(mTabControls);
        root.addView(mTabApps);
        root.addView(mTabData);
        root.addView(mTabSystem);

        // Status card
        LinearLayout statusCard = makeCard();
        statusCard.addView(makeSectionTitle("Status"));
        mStatusService = makeText("", 12, false);
        mStatusWrite = makeText("", 12, false);
        mStatusDaemon = makeText("", 12, false);
        statusCard.addView(mStatusService);
        statusCard.addView(mStatusWrite);
        statusCard.addView(mStatusDaemon);
        mStatusMagiskNote = makeMagiskNote("Edge monitor not connected. Basic features still work; flash the F22 Toolkit Magisk zip for zero-interference edge-back, corner swipe, auto zoom-out, and System Health.");
        statusCard.addView(mStatusMagiskNote);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(0, dp(8), 0, 0);
        Button a11yBtn = makeButton("Accessibility", v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bLp.setMargins(0, 0, dp(4), 0);
        btnRow.addView(a11yBtn, bLp);

        Button writeBtn = makeButton("Write perm", v -> startActivity(new Intent(
                Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + getPackageName()))));
        LinearLayout.LayoutParams bLp2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bLp2.setMargins(dp(4), 0, 0, 0);
        btnRow.addView(writeBtn, bLp2);
        statusCard.addView(btnRow);
        mTabControls.addView(statusCard);

        // Shared 100 GB Data Quota card (WE826-T2 two-way sync)
        LinearLayout quotaCard = makeCard();
        mCardQuota = quotaCard;
        quotaCard.addView(makeSectionTitle("Shared 100 GB Data Quota"));
        quotaCard.addView(makeSwitch("Auto-sync with WE826 on Wi-Fi", Prefs.isQuotaEnabled(this), (b, checked) -> {
            Prefs.get(this).edit().putBoolean(Prefs.KEY_QUOTA_ENABLED, checked).apply();
            if (checked) {
                DataQuotaManager.syncNow(this, false, (ok, msg) -> refreshStatus());
            }
        }));
        mQuotaSummary = makeText("", 13, true);
        mQuotaSummary.setPadding(0, dp(4), 0, dp(4));
        quotaCard.addView(mQuotaSummary);

        android.widget.FrameLayout barTrack = new android.widget.FrameLayout(this);
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setCornerRadius(dp(4));
        trackBg.setColor(0x33888888);
        barTrack.setBackground(trackBg);
        mQuotaBarFill = new android.view.View(this);
        GradientDrawable fillBg = new GradientDrawable();
        fillBg.setCornerRadius(dp(4));
        fillBg.setColor(0xFF2E7D32);
        mQuotaBarFill.setBackground(fillBg);
        barTrack.addView(mQuotaBarFill, new android.widget.FrameLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(8));
        barLp.setMargins(0, 0, 0, dp(6));
        quotaCard.addView(barTrack, barLp);

        mQuotaDetail = makeText("", 11, false);
        quotaCard.addView(mQuotaDetail);
        mQuotaMeta = makeText("", 10, false);
        mQuotaMeta.setAlpha(0.75f);
        mQuotaMeta.setPadding(0, dp(2), 0, dp(6));
        quotaCard.addView(mQuotaMeta);

        LinearLayout qBtnRow = new LinearLayout(this);
        qBtnRow.setOrientation(LinearLayout.HORIZONTAL);
        mQuotaSyncBtn = makeButton("Sync now", v -> {
            mQuotaSyncBtn.setEnabled(false);
            mQuotaSyncBtn.setText("Syncing…");
            DataQuotaManager.syncNow(this, true, (ok, msg) -> {
                mQuotaSyncBtn.setEnabled(true);
                mQuotaSyncBtn.setText("Sync now");
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                refreshStatus();
            });
        });
        LinearLayout.LayoutParams qb1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        qb1.setMargins(0, 0, dp(4), 0);
        qBtnRow.addView(mQuotaSyncBtn, qb1);

        Button qCfgBtn = makeButton("Router…", v -> showQuotaSettingsDialog());
        LinearLayout.LayoutParams qb2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        qb2.setMargins(dp(4), 0, 0, 0);
        qBtnRow.addView(qCfgBtn, qb2);
        quotaCard.addView(qBtnRow);

        mQuotaUsagePermBtn = makeButton("Grant Usage Access", v ->
                startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        quotaCard.addView(mQuotaUsagePermBtn);

        quotaCard.addView(makeSwitch("Alerts at 75% / 90% / 95%", Prefs.isQuotaNotifEnabled(this), (b, checked) -> {
            Prefs.get(this).edit().putBoolean(Prefs.KEY_QUOTA_NOTIF_ENABLED, checked).apply();
            if (checked && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 202);
            }
        }));
        TextView qTip = makeText("Counts only cellular data on this phone (never WE826 Wi-Fi). Add the \"100 GB Data\" Quick Settings tile for one-tap checks.", 10, false);
        qTip.setAlpha(0.65f);
        qTip.setPadding(0, dp(2), 0, 0);
        quotaCard.addView(qTip);
        mTabData.addView(quotaCard);

        // Protected App Lock card
        LinearLayout lockCard = makeCard();
        mCardAppLock = lockCard;
        lockCard.addView(makeSectionTitle("Protected App Lock"));
        lockCard.addView(makeSwitch("Enforce app lock", Prefs.isAppLockEnabled(this), (b, checked) -> {
            Prefs.get(this).edit().putBoolean(Prefs.KEY_APPLOCK_ENABLED, checked).apply();
            notifyConfigChanged();
        }));
        mStatusProtected = makeText("", 11, false);
        mStatusProtected.setAlpha(0.8f);
        mStatusProtected.setPadding(0, dp(2), 0, dp(4));
        lockCard.addView(mStatusProtected);
        lockCard.addView(makeButton("Choose protected apps…", v -> showProtectedAppsPicker()));
        mRelockPolicyBtn = makeButton("", v -> showRelockPolicyPicker());
        lockCard.addView(mRelockPolicyBtn);
        lockCard.addView(makeSwitch("Also sync Launcher3 protected apps", Prefs.isAppLockSyncLauncher3(this), (b, checked) -> {
            Prefs.get(this).edit().putBoolean(Prefs.KEY_APPLOCK_SYNC_LAUNCHER3, checked).apply();
            notifyConfigChanged();
            refreshStatus();
        }));
        TextView lockTip = makeText("Tip: uncheck \"Protected\" in Launcher3 (keep Hidden if desired) for a single prompt everywhere.", 10, false);
        lockTip.setAlpha(0.65f);
        lockTip.setPadding(0, dp(2), 0, 0);
        lockCard.addView(lockTip);
        mTabApps.addView(lockCard);

        // Per-App Auto Zoom-Out card
        LinearLayout zoomCard = makeCard();
        mCardAutoZoom = zoomCard;
        zoomCard.addView(makeSectionTitle("Per-App Auto Zoom-Out"));
        mZoomMagiskNote = makeMagiskNote("Needs Magisk daemon to switch display density cleanly.");
        zoomCard.addView(mZoomMagiskNote);
        zoomCard.addView(makeSwitch("Enable auto zoom-out", Prefs.isAutoZoomEnabled(this), (b, checked) -> {
            Prefs.get(this).edit().putBoolean(Prefs.KEY_AUTO_ZOOM_ENABLED, checked).apply();
            notifyConfigChanged();
            refreshStatus();
        }));
        mStatusAutoZoom = makeText("", 11, false);
        mStatusAutoZoom.setAlpha(0.8f);
        mStatusAutoZoom.setPadding(0, dp(2), 0, dp(4));
        zoomCard.addView(mStatusAutoZoom);
        zoomCard.addView(makeButton("Choose zoomed-out apps…", v -> showAutoZoomAppsPicker()));
        mAutoZoomDpiBtn = makeButton("", v -> showAutoZoomDpiPicker());
        zoomCard.addView(mAutoZoomDpiBtn);
        TextView zoomTip = makeText("Switches display density cleanly while selected apps are open (keeps font scale 1.28× and restores 320 dpi on exit).", 10, false);
        zoomTip.setAlpha(0.65f);
        zoomTip.setPadding(0, dp(2), 0, 0);
        zoomCard.addView(zoomTip);
        mTabApps.addView(zoomCard);

        // Multi-key long-press bindings card
        LinearLayout bindCard = makeCard();
        mCardBindings = bindCard;
        bindCard.addView(makeSectionTitle("Keypad Long-Press Bindings"));
        bindCard.addView(makeSwitch("Enable key bindings", Prefs.isAssistKeyEnabled(this), (b, checked) -> {
            Prefs.get(this).edit().putBoolean(Prefs.KEY_ASSIST_KEY_ENABLED, checked).apply();
        }));
        mBindingsContainer = new LinearLayout(this);
        mBindingsContainer.setOrientation(LinearLayout.VERTICAL);
        bindCard.addView(mBindingsContainer);

        bindCard.addView(makeButton("+ Add key binding", v -> showKeyChoiceForNewBinding()));

        int holdMs = Prefs.getAssistKeyHoldMs(this);
        mHoldTimeLabel = makeText("Hold duration: " + holdMs + " ms", 12, false);
        mHoldTimeLabel.setPadding(0, dp(6), 0, 0);
        bindCard.addView(mHoldTimeLabel);
        SeekBar sbHold = new SeekBar(this);
        sbHold.setMax(12); // 300..900 ms step 50
        sbHold.setProgress(Math.max(0, Math.min(12, (holdMs - 300) / 50)));
        sbHold.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                int ms = 300 + p * 50;
                mHoldTimeLabel.setText("Hold duration: " + ms + " ms");
                if (fromUser) {
                    Prefs.get(MainActivity.this).edit().putInt(Prefs.KEY_ASSIST_KEY_HOLD_MS, ms).apply();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        bindCard.addView(sbHold);
        mTabControls.addView(bindCard);

        // Speed Dial card
        LinearLayout sdCard = makeCard();
        mCardSpeedDial = sdCard;
        sdCard.addView(makeSectionTitle("Speed Dial (Long-Press 0–9)"));
        sdCard.addView(makeSwitch("Enable speed dial", Prefs.isSpeedDialEnabled(this), (b, checked) -> {
            Prefs.get(this).edit().putBoolean(Prefs.KEY_SPEED_DIAL_ENABLED, checked).apply();
        }));
        mSpeedScopeBtn = makeButton("", v -> {
            boolean homeOnly = !Prefs.isSpeedDialHomeOnly(this);
            Prefs.get(this).edit().putBoolean(Prefs.KEY_SPEED_DIAL_HOME_ONLY, homeOnly).apply();
            updateLabels();
        });
        sdCard.addView(mSpeedScopeBtn);

        mSpeedModeBtn = makeButton("", v -> {
            boolean direct = !Prefs.isSpeedDialDirectCall(this);
            Prefs.get(this).edit().putBoolean(Prefs.KEY_SPEED_DIAL_DIRECT_CALL, direct).apply();
            updateLabels();
            if (direct && checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.CALL_PHONE}, 201);
            }
        });
        sdCard.addView(mSpeedModeBtn);

        mSpeedDialContainer = new LinearLayout(this);
        mSpeedDialContainer.setOrientation(LinearLayout.VERTICAL);
        sdCard.addView(mSpeedDialContainer);

        sdCard.addView(makeButton("+ Assign digit (0–9)", v -> showSpeedDialDigitPicker()));
        mTabControls.addView(sdCard);

        // Corner Swipe -> Assistant card
        LinearLayout cornerCard = makeCard();
        mCardCorner = cornerCard;
        cornerCard.addView(makeSectionTitle("Corner Swipe → Assistant"));
        mCornerMagiskNote = makeMagiskNote("Needs Magisk daemon for bottom-corner swipe interception.");
        cornerCard.addView(mCornerMagiskNote);
        cornerCard.addView(makeSwitch("Enable bottom-corner swipe", Prefs.isCornerAssistEnabled(this), (b, checked) -> {
            Prefs.get(this).edit().putBoolean(Prefs.KEY_CORNER_ASSIST_ENABLED, checked).apply();
            notifyConfigChanged();
        }));
        mCornerAssistBtn = makeButton("", v -> showAssistantPicker("Corner swipe assistant", Prefs.KEY_CORNER_ASSISTANT));
        cornerCard.addView(mCornerAssistBtn);

        int cornerDp = Prefs.getCornerSizeDp(this);
        mCornerSizeLabel = makeText("Corner grab size: " + cornerDp + " dp", 12, false);
        mCornerSizeLabel.setPadding(0, dp(6), 0, 0);
        cornerCard.addView(mCornerSizeLabel);
        SeekBar sbCorner = new SeekBar(this);
        sbCorner.setMax(44); // 32..76 dp
        sbCorner.setProgress(Math.max(0, Math.min(44, cornerDp - 32)));
        sbCorner.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                int v = p + 32;
                mCornerSizeLabel.setText("Corner grab size: " + v + " dp");
                if (fromUser) {
                    Prefs.get(MainActivity.this).edit().putInt(Prefs.KEY_CORNER_SIZE_DP, v).apply();
                    notifyConfigChanged();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        cornerCard.addView(sbCorner);
        cornerCard.addView(makeButton("Test corner assistant",
                v -> sendBroadcast(new Intent(Prefs.ACTION_LAUNCH_CORNER_ASSIST))));
        mTabControls.addView(cornerCard);

        // Rotation card
        LinearLayout rotCard = makeCard();
        mCardRotate = rotCard;
        rotCard.addView(makeSectionTitle("Tilt-to-Rotate Button"));
        rotCard.addView(makeSwitch("Enable rotate suggestion", Prefs.isRotateEnabled(this), (b, checked) -> {
            Prefs.get(this).edit().putBoolean(Prefs.KEY_ROTATE_ENABLED, checked).apply();
            notifyConfigChanged();
        }));
        rotCard.addView(makeSwitch("Allow 180° upside-down", Prefs.isRotateAllow180(this), (b, checked) -> {
            Prefs.get(this).edit().putBoolean(Prefs.KEY_ROTATE_ALLOW_180, checked).apply();
            notifyConfigChanged();
        }));
        int timeoutSec = Prefs.getRotateTimeoutMs(this) / 1000;
        mTimeoutLabel = makeText("Auto-hide timeout: " + timeoutSec + " s", 12, false);
        mTimeoutLabel.setPadding(0, dp(6), 0, 0);
        rotCard.addView(mTimeoutLabel);
        SeekBar sbTimeout = new SeekBar(this);
        sbTimeout.setMax(8);
        sbTimeout.setProgress(Math.max(0, Math.min(8, timeoutSec - 2)));
        sbTimeout.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int p, boolean fromUser) {
                int sec = p + 2;
                mTimeoutLabel.setText("Auto-hide timeout: " + sec + " s");
                if (fromUser) {
                    Prefs.get(MainActivity.this).edit().putInt(Prefs.KEY_ROTATE_TIMEOUT_MS, sec * 1000).apply();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        rotCard.addView(sbTimeout);
        rotCard.addView(makeButton("Preview rotate button",
                v -> sendBroadcast(new Intent(Prefs.ACTION_PREVIEW_ROTATE))));
        mTabControls.addView(rotCard);

        // Edge back card
        LinearLayout backCard = makeCard();
        mCardEdgeBack = backCard;
        backCard.addView(makeSectionTitle("Edge-Back Gestures"));
        backCard.addView(makeSwitch("Enable left/right edge back", Prefs.isEdgeBackEnabled(this), (b, checked) -> {
            Prefs.get(this).edit().putBoolean(Prefs.KEY_EDGE_BACK_ENABLED, checked).apply();
            notifyConfigChanged();
        }));
        backCard.addView(makeSwitch("Haptic tick at threshold", Prefs.isEdgeHaptics(this), (b, checked) -> {
            Prefs.get(this).edit().putBoolean(Prefs.KEY_EDGE_HAPTICS, checked).apply();
        }));
        int widthDp = Prefs.getEdgeWidthDp(this);
        mEdgeWidthLabel = makeText("Edge grab width: " + widthDp + " dp", 12, false);
        mEdgeWidthLabel.setPadding(0, dp(6), 0, 0);
        backCard.addView(mEdgeWidthLabel);
        SeekBar sbWidth = new SeekBar(this);
        sbWidth.setMax(26);
        sbWidth.setProgress(Math.max(0, Math.min(26, widthDp - 14)));
        sbWidth.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int p, boolean fromUser) {
                int w = p + 14;
                mEdgeWidthLabel.setText("Edge grab width: " + w + " dp");
                if (fromUser) {
                    Prefs.get(MainActivity.this).edit().putInt(Prefs.KEY_EDGE_WIDTH_DP, w).apply();
                    notifyConfigChanged();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar s) {}
            @Override public void onStopTrackingTouch(SeekBar s) {}
        });
        backCard.addView(sbWidth);
        backCard.addView(makeSwitch("Fallback touch strips (if daemon off)", Prefs.isEdgeFallbackStrips(this), (b, checked) -> {
            Prefs.get(this).edit().putBoolean(Prefs.KEY_EDGE_FALLBACK_STRIPS, checked).apply();
            notifyConfigChanged();
        }));
        mTabControls.addView(backCard);

        // System tab: Quick toggles + Live health dashboard
        LinearLayout sysToggleCard = makeCard();
        mCardSysToggle = sysToggleCard;
        sysToggleCard.addView(makeSectionTitle("Device Toggles"));
        mSysMagiskNote = makeMagiskNote("Needs Magisk daemon to read/change system fixes and toggles.");
        sysToggleCard.addView(mSysMagiskNote);
        mHealthPowerBtn = makeButton("Red Power key: Checking…", v -> {
            SystemHealthHelper.Snapshot s = SystemHealthHelper.getSnapshot();
            int next = (s.powerButtonAction == 0) ? 1 : 0;
            Intent it = new Intent(Prefs.ACTION_SET_POWER_ACTION).setPackage(getPackageName());
            it.putExtra(Prefs.EXTRA_VALUE_INT, next);
            sendBroadcast(it);
            mHandler.postDelayed(this::refreshHealthCard, 700);
        });
        sysToggleCard.addView(mHealthPowerBtn);

        mHealthMobBtn = makeButton("Mobile data always on: Checking…", v -> {
            SystemHealthHelper.Snapshot s = SystemHealthHelper.getSnapshot();
            int next = (s.mobileDataAlwaysOn == 0) ? 1 : 0;
            Intent it = new Intent(Prefs.ACTION_SET_MOBILE_ALWAYS_ON).setPackage(getPackageName());
            it.putExtra(Prefs.EXTRA_VALUE_INT, next);
            sendBroadcast(it);
            mHandler.postDelayed(this::refreshHealthCard, 700);
        });
        sysToggleCard.addView(mHealthMobBtn);

        TextView sysTip = makeText("Changes persist in system settings and restore cleanly after checking.", 10, false);
        sysTip.setAlpha(0.65f);
        sysTip.setPadding(0, dp(2), 0, 0);
        sysToggleCard.addView(sysTip);
        mTabSystem.addView(sysToggleCard);

        LinearLayout healthCard = makeCard();
        mCardHealth = healthCard;
        healthCard.addView(makeSectionTitle("System Fixes Health"));
        mHealthStatus = makeText("Tap Check now to read live patch & Doze status.", 11, false);
        mHealthStatus.setLineSpacing(dp(2), 1.0f);
        healthCard.addView(mHealthStatus);
        mHealthMeta = makeText("", 10, false);
        mHealthMeta.setAlpha(0.7f);
        mHealthMeta.setPadding(0, dp(4), 0, dp(6));
        healthCard.addView(mHealthMeta);

        mHealthEtarBtn = makeButton("Whitelist Etar in Doze", v -> {
            Intent it = new Intent(Prefs.ACTION_DOZE_ALLOW_PKG).setPackage(getPackageName());
            it.putExtra(Prefs.EXTRA_PACKAGE, "ws.xsoh.etar");
            sendBroadcast(it);
            Toast.makeText(this, "Whitelisting Etar…", Toast.LENGTH_SHORT).show();
            mHandler.postDelayed(this::refreshHealthCard, 900);
        });
        mHealthEtarBtn.setVisibility(android.view.View.GONE);
        healthCard.addView(mHealthEtarBtn);

        healthCard.addView(makeButton("Check now", v -> requestHealthCheck()));
        mTabSystem.addView(healthCard);

        setContentView(scroll);
        applyModuleVisibility();
        updateLabels();
        refreshLists();
        refreshStatus();
    }

    private void applyModuleVisibility() {
        boolean hasControls = ToolkitModules.anyInTab(this, "controls");
        boolean hasApps = ToolkitModules.anyInTab(this, "apps");
        boolean hasData = ToolkitModules.anyInTab(this, "data");
        boolean hasSystem = ToolkitModules.anyInTab(this, "system");
        boolean any = hasControls || hasApps || hasData || hasSystem;

        mCardRotate.setVisibility(ToolkitModules.isEnabled(this, ToolkitModules.ROTATE)
                ? android.view.View.VISIBLE : android.view.View.GONE);
        mCardEdgeBack.setVisibility(ToolkitModules.isEnabled(this, ToolkitModules.EDGE_BACK)
                ? android.view.View.VISIBLE : android.view.View.GONE);
        mCardCorner.setVisibility(ToolkitModules.isEnabled(this, ToolkitModules.CORNER_ASSIST)
                ? android.view.View.VISIBLE : android.view.View.GONE);
        mCardBindings.setVisibility(ToolkitModules.isEnabled(this, ToolkitModules.KEY_BINDINGS)
                ? android.view.View.VISIBLE : android.view.View.GONE);
        mCardSpeedDial.setVisibility(ToolkitModules.isEnabled(this, ToolkitModules.SPEED_DIAL)
                ? android.view.View.VISIBLE : android.view.View.GONE);
        mCardAppLock.setVisibility(ToolkitModules.isEnabled(this, ToolkitModules.APP_LOCK)
                ? android.view.View.VISIBLE : android.view.View.GONE);
        mCardAutoZoom.setVisibility(ToolkitModules.isEnabled(this, ToolkitModules.AUTO_ZOOM)
                ? android.view.View.VISIBLE : android.view.View.GONE);
        mCardQuota.setVisibility(hasData ? android.view.View.VISIBLE : android.view.View.GONE);
        mCardSysToggle.setVisibility(hasSystem ? android.view.View.VISIBLE : android.view.View.GONE);
        mCardHealth.setVisibility(hasSystem ? android.view.View.VISIBLE : android.view.View.GONE);

        mEmptyStateCard.setVisibility(any ? android.view.View.GONE : android.view.View.VISIBLE);
        mTabBar.setVisibility(any ? android.view.View.VISIBLE : android.view.View.GONE);

        boolean[] tabVis = {hasControls, hasApps, hasData, hasSystem};
        int firstVis = -1;
        for (int i = 0; i < 4; i++) {
            mTabButtons[i].setVisibility(tabVis[i] ? android.view.View.VISIBLE : android.view.View.GONE);
            if (tabVis[i] && firstVis < 0) firstVis = i;
        }
        if (!any) {
            mTabControls.setVisibility(android.view.View.GONE);
            mTabApps.setVisibility(android.view.View.GONE);
            mTabData.setVisibility(android.view.View.GONE);
            mTabSystem.setVisibility(android.view.View.GONE);
        } else if (mActiveTab < 0 || mActiveTab > 3 || !tabVis[mActiveTab]) {
            selectTab(firstVis);
        } else {
            selectTab(mActiveTab);
        }
    }

    private void showModulesDialog() {
        final String[] labels = new String[ToolkitModules.ALL.length];
        final boolean[] checked = new boolean[ToolkitModules.ALL.length];
        final java.util.Set<String> selected = new java.util.LinkedHashSet<>(ToolkitModules.getEnabled(this));
        for (int i = 0; i < ToolkitModules.ALL.length; i++) {
            ToolkitModules.ModuleDef m = ToolkitModules.ALL[i];
            String badge = m.needsMagisk ? " [Needs Magisk]" : "";
            labels[i] = m.label + badge + "\n" + m.summary + " · " + m.magiskNote;
            checked[i] = selected.contains(m.id);
        }
        new AlertDialog.Builder(this)
                .setTitle("Manage modules")
                .setMultiChoiceItems(labels, checked, (d, which, isChecked) -> {
                    String id = ToolkitModules.ALL[which].id;
                    if (isChecked) selected.add(id); else selected.remove(id);
                })
                .setPositiveButton("Save", (d, w) -> {
                    ToolkitModules.save(this, selected);
                    notifyConfigChanged();
                    applyModuleVisibility();
                    refreshStatus();
                })
                .setNeutralButton("Presets…", (d, w) -> showPresetsDialog())
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showPresetsDialog() {
        String[] names = {
                "Minimal (Rotate + Edge-Back)",
                "F22 Essentials (no router)",
                "All 9 features",
                "All OFF (fresh state)"
        };
        new AlertDialog.Builder(this)
                .setTitle("Module presets")
                .setItems(names, (d, which) -> {
                    java.util.Set<String> next;
                    if (which == 0) next = ToolkitModules.presetMinimal();
                    else if (which == 1) next = ToolkitModules.presetEssentialsNoRouter();
                    else if (which == 2) next = ToolkitModules.presetAll();
                    else next = new java.util.LinkedHashSet<>();
                    ToolkitModules.save(this, next);
                    notifyConfigChanged();
                    applyModuleVisibility();
                    refreshStatus();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        registerReceiver(mKeyDetectedReceiver, new IntentFilter(Prefs.ACTION_KEY_DETECTED), Context.RECEIVER_NOT_EXPORTED);
        updateLabels();
        refreshLists();
        refreshStatus();
        mHandler.postDelayed(mRefreshRunnable, 1200);
    }

    @Override
    protected void onPause() {
        Prefs.detectingKey = false;
        mDetectForNewBinding = false;
        try { unregisterReceiver(mKeyDetectedReceiver); } catch (Throwable ignored) {}
        mHandler.removeCallbacks(mRefreshRunnable);
        super.onPause();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        String name = null;
        String number = null;
        try (Cursor c = getContentResolver().query(
                uri,
                new String[]{
                        ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                        ContactsContract.CommonDataKinds.Phone.NUMBER
                },
                null, null, null)) {
            if (c != null && c.moveToFirst()) {
                name = c.getString(0);
                number = c.getString(1);
            }
        } catch (Throwable t) {
            Toast.makeText(this, "Could not read contact", Toast.LENGTH_SHORT).show();
            return;
        }
        if (number == null || number.trim().isEmpty()) {
            Toast.makeText(this, "Contact has no phone number", Toast.LENGTH_SHORT).show();
            return;
        }
        number = number.trim();
        if (name == null || name.trim().isEmpty()) name = number;

        if (requestCode == REQ_PICK_SPEED_DIAL_CONTACT && mPendingSpeedDialDigit >= 0) {
            Prefs.setSpeedDial(this, mPendingSpeedDialDigit, number, name);
            mPendingSpeedDialDigit = -1;
            refreshLists();
        } else if (requestCode == REQ_PICK_BINDING_CONTACT && mPendingBindingKey > 0) {
            Prefs.upsertKeyBinding(this,
                    new Prefs.KeyBinding(mPendingBindingKey, Prefs.PREFIX_CALL + number, "Call " + name));
            mPendingBindingKey = 0;
            refreshLists();
        }
    }

    private void refreshLists() {
        mBindingsContainer.removeAllViews();
        List<Prefs.KeyBinding> bindings = Prefs.getKeyBindings(this);
        if (bindings.isEmpty()) {
            TextView empty = makeText("No bindings yet.", 11, false);
            empty.setAlpha(0.7f);
            mBindingsContainer.addView(empty);
        } else {
            for (Prefs.KeyBinding b : bindings) {
                Button row = makeButton(Prefs.formatKeyName(b.keyCode) + " → " + b.label,
                        v -> showEditBindingDialog(b));
                mBindingsContainer.addView(row);
            }
        }

        mSpeedDialContainer.removeAllViews();
        Map<Integer, Prefs.SpeedDialEntry> sds = Prefs.getSpeedDials(this);
        if (sds.isEmpty()) {
            TextView empty = makeText("No speed dials assigned yet.", 11, false);
            empty.setAlpha(0.7f);
            mSpeedDialContainer.addView(empty);
        } else {
            for (Prefs.SpeedDialEntry e : sds.values()) {
                Button row = makeButton(e.digit + " → " + e.name + (e.name.equals(e.number) ? "" : " (" + e.number + ")"),
                        v -> showSpeedDialActionPicker(e.digit, e));
                mSpeedDialContainer.addView(row);
            }
        }
    }

    private void showEditBindingDialog(Prefs.KeyBinding b) {
        String[] opts = {"Change action", "Change key", "Remove binding"};
        new AlertDialog.Builder(this)
                .setTitle(Prefs.formatKeyName(b.keyCode) + " → " + b.label)
                .setItems(opts, (d, which) -> {
                    if (which == 0) {
                        showBindingTargetPicker(b.keyCode);
                    } else if (which == 1) {
                        Prefs.removeKeyBinding(this, b.keyCode);
                        refreshLists();
                        showKeyChoiceForNewBinding();
                    } else {
                        Prefs.removeKeyBinding(this, b.keyCode);
                        refreshLists();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showKeyChoiceForNewBinding() {
        final int[] codes = {
                KeyEvent.KEYCODE_CALL,
                KeyEvent.KEYCODE_MENU,
                KeyEvent.KEYCODE_BACK,
                KeyEvent.KEYCODE_DPAD_CENTER,
                KeyEvent.KEYCODE_STAR,
                KeyEvent.KEYCODE_POUND,
                -1
        };
        String[] labels = {
                "Call / Phone",
                "Menu",
                "Back",
                "OK / Center",
                "Star (*)",
                "Pound (#)",
                "Detect next physical key press…"
        };
        new AlertDialog.Builder(this)
                .setTitle("Pick physical button")
                .setItems(labels, (d, which) -> {
                    if (codes[which] == -1) {
                        mDetectForNewBinding = true;
                        sendBroadcast(new Intent(Prefs.ACTION_DETECT_KEY));
                        Toast.makeText(this, "Press the physical button now…", Toast.LENGTH_LONG).show();
                    } else {
                        showBindingTargetPicker(codes[which]);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showBindingTargetPicker(int keyCode) {
        String[] categories = {
                "Assistant (Gemini / default / etc.)",
                "Open an installed app…",
                "Call a contact…",
                "Call a phone number…"
        };
        new AlertDialog.Builder(this)
                .setTitle("Long-press " + Prefs.formatKeyName(keyCode))
                .setItems(categories, (d, which) -> {
                    if (which == 0) {
                        List<AssistantHelper.Choice> choices = AssistantHelper.queryChoices(this);
                        String[] labels = new String[choices.size()];
                        for (int i = 0; i < choices.size(); i++) labels[i] = choices.get(i).label;
                        new AlertDialog.Builder(this)
                                .setTitle("Pick assistant")
                                .setItems(labels, (d2, i2) -> {
                                    AssistantHelper.Choice c = choices.get(i2);
                                    if (Prefs.ASSIST_NONE.equals(c.value)) {
                                        Prefs.removeKeyBinding(this, keyCode);
                                    } else {
                                        Prefs.upsertKeyBinding(this, new Prefs.KeyBinding(
                                                keyCode, c.value, AssistantHelper.getDisplayLabel(this, c.value)));
                                    }
                                    refreshLists();
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                    } else if (which == 1) {
                        List<AssistantHelper.Choice> apps = AssistantHelper.queryLaunchableApps(this);
                        String[] labels = new String[apps.size()];
                        for (int i = 0; i < apps.size(); i++) labels[i] = apps.get(i).label;
                        new AlertDialog.Builder(this)
                                .setTitle("Pick app")
                                .setItems(labels, (d2, i2) -> {
                                    AssistantHelper.Choice c = apps.get(i2);
                                    Prefs.upsertKeyBinding(this, new Prefs.KeyBinding(keyCode, c.value, c.label));
                                    refreshLists();
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                    } else if (which == 2) {
                        mPendingBindingKey = keyCode;
                        launchContactPicker(REQ_PICK_BINDING_CONTACT);
                    } else {
                        showNumberDialog("Call number on long-press", "", "", (num, nm) -> {
                            Prefs.upsertKeyBinding(this, new Prefs.KeyBinding(
                                    keyCode, Prefs.PREFIX_CALL + num, "Call " + nm));
                            refreshLists();
                        });
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showSpeedDialDigitPicker() {
        String[] digits = {"2", "3", "4", "5", "6", "7", "8", "9", "1", "0"};
        new AlertDialog.Builder(this)
                .setTitle("Pick number key")
                .setItems(digits, (d, which) -> {
                    int digit = Integer.parseInt(digits[which]);
                    showSpeedDialActionPicker(digit, Prefs.getSpeedDials(this).get(digit));
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showSpeedDialActionPicker(int digit, Prefs.SpeedDialEntry existing) {
        String[] opts = existing != null
                ? new String[]{"Pick contact…", "Enter phone number…", "Test call", "Clear digit " + digit}
                : new String[]{"Pick contact…", "Enter phone number…"};
        new AlertDialog.Builder(this)
                .setTitle("Speed dial key " + digit)
                .setItems(opts, (d, which) -> {
                    if (which == 0) {
                        mPendingSpeedDialDigit = digit;
                        launchContactPicker(REQ_PICK_SPEED_DIAL_CONTACT);
                    } else if (which == 1) {
                        showNumberDialog("Speed dial " + digit,
                                existing != null ? existing.number : "",
                                existing != null ? existing.name : "",
                                (num, nm) -> {
                                    Prefs.setSpeedDial(this, digit, num, nm);
                                    refreshLists();
                                });
                    } else if (which == 2 && existing != null) {
                        AssistantHelper.placeCall(this, existing.number, Prefs.isSpeedDialDirectCall(this));
                    } else if (which == 3) {
                        Prefs.setSpeedDial(this, digit, "", "");
                        refreshLists();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void launchContactPicker(int reqCode) {
        try {
            Intent pick = new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI);
            startActivityForResult(pick, reqCode);
        } catch (Throwable t) {
            Toast.makeText(this, "No contact picker available", Toast.LENGTH_SHORT).show();
        }
    }

    private interface NumberCallback {
        void onSave(String number, String name);
    }

    private void showNumberDialog(String title, String curNum, String curName, NumberCallback cb) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(10), dp(18), 0);

        EditText etNum = new EditText(this);
        etNum.setHint("Phone number");
        etNum.setInputType(InputType.TYPE_CLASS_PHONE);
        etNum.setText(curNum);
        box.addView(etNum);

        EditText etName = new EditText(this);
        etName.setHint("Label (optional)");
        etName.setText(curName);
        box.addView(etName);

        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    String num = etNum.getText().toString().trim();
                    String nm = etName.getText().toString().trim();
                    if (!num.isEmpty()) cb.onSave(num, nm.isEmpty() ? num : nm);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showAssistantPicker(String title, final String prefKey) {
        final List<AssistantHelper.Choice> choices = AssistantHelper.queryChoices(this);
        String current = Prefs.get(this).getString(prefKey, Prefs.ASSIST_GEMINI_OVERLAY);
        String[] labels = new String[choices.size()];
        int checked = 0;
        for (int i = 0; i < choices.size(); i++) {
            labels[i] = choices.get(i).label;
            if (choices.get(i).value.equals(current)) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    Prefs.get(this).edit().putString(prefKey, choices.get(which).value).apply();
                    updateLabels();
                    notifyConfigChanged();
                    dialog.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showProtectedAppsPicker() {
        final List<AssistantHelper.Choice> apps = AssistantHelper.queryLaunchableApps(this);
        final java.util.Set<String> selected = new java.util.LinkedHashSet<>(Prefs.getManualProtectedPackages(this));
        final String[] pkgs = new String[apps.size()];
        final String[] labels = new String[apps.size()];
        final boolean[] checked = new boolean[apps.size()];
        for (int i = 0; i < apps.size(); i++) {
            AssistantHelper.Choice c = apps.get(i);
            String pkg = c.value.startsWith(Prefs.PREFIX_APP)
                    ? c.value.substring(Prefs.PREFIX_APP.length()) : c.value;
            pkgs[i] = pkg;
            labels[i] = c.label;
            checked[i] = selected.contains(pkg);
        }
        new AlertDialog.Builder(this)
                .setTitle("Protected apps")
                .setMultiChoiceItems(labels, checked, (dialog, which, isChecked) -> {
                    if (isChecked) {
                        selected.add(pkgs[which]);
                    } else {
                        selected.remove(pkgs[which]);
                    }
                })
                .setPositiveButton("Save", (dialog, which) -> {
                    Prefs.saveManualProtectedPackages(this, selected);
                    Prefs.updateProtectedPackagesCache(Prefs.getEffectiveProtectedPackages(this), Prefs.trustDbSynced);
                    notifyConfigChanged();
                    refreshStatus();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showAutoZoomAppsPicker() {
        final List<AssistantHelper.Choice> apps = AssistantHelper.queryLaunchableApps(this);
        final java.util.Set<String> selected = new java.util.LinkedHashSet<>(Prefs.getAutoZoomPackages(this));
        final String[] pkgs = new String[apps.size()];
        final String[] labels = new String[apps.size()];
        final boolean[] checked = new boolean[apps.size()];
        for (int i = 0; i < apps.size(); i++) {
            AssistantHelper.Choice c = apps.get(i);
            String pkg = c.value.startsWith(Prefs.PREFIX_APP)
                    ? c.value.substring(Prefs.PREFIX_APP.length()) : c.value;
            pkgs[i] = pkg;
            labels[i] = c.label;
            checked[i] = selected.contains(pkg);
        }
        new AlertDialog.Builder(this)
                .setTitle("Zoomed-out apps")
                .setMultiChoiceItems(labels, checked, (dialog, which, isChecked) -> {
                    if (isChecked) {
                        selected.add(pkgs[which]);
                    } else {
                        selected.remove(pkgs[which]);
                    }
                })
                .setPositiveButton("Save", (dialog, which) -> {
                    Prefs.saveAutoZoomPackages(this, selected);
                    notifyConfigChanged();
                    refreshStatus();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showAutoZoomDpiPicker() {
        final int[] values = {213, 240, 260, 280};
        String[] labels = new String[values.length];
        int current = Prefs.getAutoZoomDpi(this);
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            labels[i] = Prefs.getAutoZoomDpiLabel(values[i]);
            if (values[i] == current) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle("Zoom level (per-app)")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    Prefs.get(this).edit().putInt(Prefs.KEY_AUTO_ZOOM_DPI, values[which]).apply();
                    updateLabels();
                    notifyConfigChanged();
                    dialog.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showRelockPolicyPicker() {
        final long[] values = {0L, 30_000L, 60_000L, 300_000L, -1L};
        String[] labels = new String[values.length];
        long current = Prefs.getAppLockRelockMs(this);
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            labels[i] = Prefs.getRelockLabel(values[i]);
            if (values[i] == current) checked = i;
        }
        new AlertDialog.Builder(this)
                .setTitle("Relock policy")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    Prefs.get(this).edit().putLong(Prefs.KEY_APPLOCK_RELOCK_MS, values[which]).apply();
                    updateLabels();
                    dialog.dismiss();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void updateLabels() {
        if (mRelockPolicyBtn != null) {
            mRelockPolicyBtn.setText("Relock: " + Prefs.getRelockLabel(Prefs.getAppLockRelockMs(this)));
        }
        if (mAutoZoomDpiBtn != null) {
            mAutoZoomDpiBtn.setText("Zoom level: " + Prefs.getAutoZoomDpiLabel(Prefs.getAutoZoomDpi(this)));
        }
        if (mCornerAssistBtn != null) {
            mCornerAssistBtn.setText("Assistant: " + AssistantHelper.getDisplayLabel(this, Prefs.getCornerAssistant(this)));
        }
        if (mSpeedScopeBtn != null) {
            mSpeedScopeBtn.setText("Scope: " + (Prefs.isSpeedDialHomeOnly(this)
                    ? "Home screen only" : "Everywhere (except Dialer)"));
        }
        if (mSpeedModeBtn != null) {
            boolean direct = Prefs.isSpeedDialDirectCall(this);
            boolean granted = checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
            mSpeedModeBtn.setText("Action: " + (direct
                    ? (granted ? "Direct call" : "Direct call (needs perm)")
                    : "Open dialer"));
        }
    }

    private void refreshStatus() {
        boolean svc = Prefs.serviceRunning;
        boolean canWrite = Settings.System.canWrite(this);
        boolean daemon = Prefs.daemonConnected;
        mStatusService.setText("Service: " + (svc ? "Active" : "Disabled"));
        mStatusWrite.setText("Modify settings: " + (canWrite ? "Granted" : "Missing"));
        mStatusDaemon.setText("Edge monitor: " + (daemon ? ("Active (" + Prefs.daemonMode + ")") : "Not connected"));
        int magiskVis = daemon ? android.view.View.GONE : android.view.View.VISIBLE;
        if (mStatusMagiskNote != null) mStatusMagiskNote.setVisibility(magiskVis);
        if (mCornerMagiskNote != null) mCornerMagiskNote.setVisibility(magiskVis);
        if (mZoomMagiskNote != null) mZoomMagiskNote.setVisibility(magiskVis);
        if (mSysMagiskNote != null) mSysMagiskNote.setVisibility(magiskVis);
        if (mStatusProtected != null) {
            KeyguardManager km = getSystemService(KeyguardManager.class);
            if (km != null && !km.isDeviceSecure()) {
                mStatusProtected.setText("Set a device PIN/lock screen to enable app lock.");
            } else {
                java.util.Set<String> pkgs = Prefs.getEffectiveProtectedPackages(this);
                if (pkgs.isEmpty()) {
                    mStatusProtected.setText("Locked apps: none selected");
                } else {
                    StringBuilder sb = new StringBuilder("Locked apps: ");
                    int i = 0;
                    for (String pkg : pkgs) {
                        if (i++ > 0) sb.append(", ");
                        sb.append(AssistantHelper.getDisplayLabel(this, Prefs.PREFIX_APP + pkg));
                    }
                    mStatusProtected.setText(sb.toString());
                }
            }
        }
        if (mStatusAutoZoom != null) {
            java.util.Set<String> zpkgs = Prefs.getAutoZoomPackages(this);
            if (zpkgs.isEmpty()) {
                mStatusAutoZoom.setText("Zoomed apps: none selected");
            } else {
                StringBuilder sb = new StringBuilder("Zoomed apps: ");
                int i = 0;
                for (String pkg : zpkgs) {
                    if (i++ > 0) sb.append(", ");
                    sb.append(AssistantHelper.getDisplayLabel(this, Prefs.PREFIX_APP + pkg));
                }
                mStatusAutoZoom.setText(sb.toString());
            }
        }
        refreshQuotaCard();
        refreshHealthCard();
    }

    private void selectTab(int idx) {
        mActiveTab = idx;
        mTabControls.setVisibility(idx == 0 ? android.view.View.VISIBLE : android.view.View.GONE);
        mTabApps.setVisibility(idx == 1 ? android.view.View.VISIBLE : android.view.View.GONE);
        mTabData.setVisibility(idx == 2 ? android.view.View.VISIBLE : android.view.View.GONE);
        mTabSystem.setVisibility(idx == 3 ? android.view.View.VISIBLE : android.view.View.GONE);
        for (int i = 0; i < mTabButtons.length; i++) {
            mTabButtons[i].setAlpha(i == idx ? 1.0f : 0.55f);
            mTabButtons[i].setTypeface(null, i == idx ? Typeface.BOLD : Typeface.NORMAL);
        }
        if (idx == 3) {
            requestHealthCheck();
        }
    }

    private void requestHealthCheck() {
        if (!Prefs.daemonConnected) {
            Toast.makeText(this, "Edge monitor daemon not connected", Toast.LENGTH_SHORT).show();
            return;
        }
        sendBroadcast(new Intent(Prefs.ACTION_HEALTH_QUERY).setPackage(getPackageName()));
        mHandler.postDelayed(this::refreshHealthCard, 900);
    }

    private void refreshHealthCard() {
        if (mHealthStatus == null) return;
        SystemHealthHelper.Snapshot s = SystemHealthHelper.getSnapshot();
        if (!s.valid) {
            mHealthPowerBtn.setText("Red Power key: Tap Check now");
            mHealthMobBtn.setText("Mobile data always on: Tap Check now");
            mHealthStatus.setText("Not checked yet. Open System tab or tap Check now.");
            mHealthMeta.setText("");
            mHealthEtarBtn.setVisibility(android.view.View.GONE);
            return;
        }
        mHealthPowerBtn.setText("Red Power key: "
                + (s.powerButtonAction == 0 ? "Direct lock (0)" : (s.powerButtonAction == 1 ? "Home first (1)" : "Default/unset")));
        mHealthMobBtn.setText("Mobile data always on: "
                + (s.mobileDataAlwaysOn == 0 ? "Off (0, battery best)" : (s.mobileDataAlwaysOn == 1 ? "On (1)" : "Unset")));

        StringBuilder sb = new StringBuilder();
        sb.append("bpf_netmaps_fix: ").append(SystemHealthHelper.describeConnectivity(s.connectivitySha)).append('\n');
        sb.append("services.jar: ").append(SystemHealthHelper.describeServices(s.servicesSha)).append('\n');
        sb.append("enable_doze: ").append(s.dozeOverlayHidden ? "OK (overlay hidden)" : "MISSING (disabled!)")
                .append(s.dozeDeepEnabled ? " · Deep ON" : " · Deep OFF").append('\n');
        sb.append("hide_broken_sensors: ").append(SystemHealthHelper.describeSensors(s.sensorsSha)).append('\n');
        sb.append("los_dialer_messaging: ").append(SystemHealthHelper.describeAudioPolicy(s.audioPolicySha))
                .append(s.incall2Rows ? " · 2-row ON" : " · 2-row OFF").append('\n');
        sb.append("Doze whitelist: microG=").append(s.gmsWhitelisted ? "OK" : "MISSING");
        if (s.etarInstalled) {
            sb.append(" · Etar=").append(s.etarWhitelisted ? "OK" : "MISSING");
        }
        mHealthStatus.setText(sb.toString());
        mHealthMeta.setText("Checked " + DataQuotaManager.fmtAgo(s.checkedAtMs));
        mHealthEtarBtn.setVisibility(s.etarInstalled && !s.etarWhitelisted
                ? android.view.View.VISIBLE : android.view.View.GONE);
    }

    private void refreshQuotaCard() {
        if (mQuotaSummary == null) return;
        DataQuotaManager.Snapshot s = DataQuotaManager.getSnapshot(this);
        boolean usageOk = DataQuotaManager.hasUsageAccess(this);
        if (mQuotaUsagePermBtn != null) {
            mQuotaUsagePermBtn.setVisibility(usageOk ? android.view.View.GONE : android.view.View.VISIBLE);
        }

        if (s.hasRouterData) {
            mQuotaSummary.setText(String.format(java.util.Locale.US, "%s / %s (%.1f%%)",
                    DataQuotaManager.fmtBytes(s.combinedBytes),
                    DataQuotaManager.fmtBytes(s.quotaBytes),
                    s.pct));
            StringBuilder detail = new StringBuilder();
            detail.append("Router: ").append(DataQuotaManager.fmtBytes(s.routerBytes))
                    .append(" · Phone (cell): ").append(DataQuotaManager.fmtBytes(s.phoneBytes));
            if ("kernel".equals(s.cellSource)) {
                detail.append(" [kernel]");
            }
            if (s.offsetBytes != 0L) {
                detail.append(" · Offset: ").append(DataQuotaManager.fmtSignedBytes(s.offsetBytes));
            }
            mQuotaDetail.setText(detail.toString());

            String meta = DataQuotaManager.fmtBytes(s.remainingBytes) + " left · "
                    + DataQuotaManager.fmtBytes(s.safePaceBytes) + "/day · "
                    + s.daysLeft + (s.daysLeft == 1 ? " day" : " days")
                    + (s.nextReset.isEmpty() ? "" : " (" + s.nextReset + ")")
                    + " · synced " + DataQuotaManager.fmtAgo(s.lastSyncMs);
            if (!s.lastError.isEmpty()) {
                meta += " · " + s.lastError;
            }
            mQuotaMeta.setText(meta);

            final double clamped = Math.max(0.0, Math.min(100.0, s.pct));
            final int color = s.pct >= 90.0 ? 0xFFC62828 : (s.pct >= 70.0 ? 0xFFEF6C00 : 0xFF2E7D32);
            if (mQuotaBarFill.getBackground() instanceof GradientDrawable) {
                ((GradientDrawable) mQuotaBarFill.getBackground()).setColor(color);
            }
            final android.view.View parent = (android.view.View) mQuotaBarFill.getParent();
            parent.post(() -> {
                int w = parent.getWidth();
                if (w > 0) {
                    ViewGroup.LayoutParams lp = mQuotaBarFill.getLayoutParams();
                    lp.width = Math.max(clamped > 0.0 ? dp(4) : 0, (int) Math.round(w * (clamped / 100.0)));
                    mQuotaBarFill.setLayoutParams(lp);
                }
            });
        } else {
            mQuotaSummary.setText("Not synced yet");
            mQuotaDetail.setText("Phone (cell): " + DataQuotaManager.fmtBytes(s.phoneBytes)
                    + (usageOk ? "" : " (grant Usage Access)"));
            mQuotaMeta.setText(s.lastError.isEmpty()
                    ? "Connect to WE826 Wi-Fi and tap Sync now."
                    : ("Last status: " + s.lastError));
        }
    }

    private void showQuotaSettingsDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(10), dp(16), 0);

        box.addView(makeText("Router endpoint URL", 11, true));
        EditText urlEt = new EditText(this);
        urlEt.setText(Prefs.getQuotaRouterUrl(this));
        urlEt.setSingleLine(true);
        urlEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        box.addView(urlEt);

        TextView tokLbl = makeText("Optional token (/etc/sim_quota.token)", 11, true);
        tokLbl.setPadding(0, dp(8), 0, 0);
        box.addView(tokLbl);
        EditText tokEt = new EditText(this);
        tokEt.setHint("Leave blank if token file not set");
        tokEt.setText(Prefs.getQuotaToken(this));
        tokEt.setSingleLine(true);
        tokEt.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(tokEt);

        new AlertDialog.Builder(this)
                .setTitle("WE826 Quota Sync Settings")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    String u = urlEt.getText().toString().trim();
                    if (u.isEmpty()) u = Prefs.DEFAULT_QUOTA_ROUTER_URL;
                    Prefs.get(this).edit()
                            .putString(Prefs.KEY_QUOTA_ROUTER_URL, u)
                            .putString(Prefs.KEY_QUOTA_TOKEN, tokEt.getText().toString().trim())
                            .apply();
                    Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void notifyConfigChanged() {
        sendBroadcast(new Intent(Prefs.ACTION_CONFIG_CHANGED));
    }

    private Button makeButton(String text, android.view.View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setOnClickListener(listener);
        return b;
    }

    private LinearLayout makeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(0x18888888);
        card.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(10));
        card.setLayoutParams(lp);
        return card;
    }

    private TextView makeMagiskNote(String text) {
        TextView tv = makeText(text, 10, true);
        tv.setTextColor(0xFFEF6C00);
        tv.setPadding(0, dp(2), 0, dp(4));
        tv.setVisibility(android.view.View.GONE);
        return tv;
    }

    private TextView makeSectionTitle(String text) {
        TextView tv = makeText(text, 13, true);
        tv.setPadding(0, 0, 0, dp(4));
        return tv;
    }

    private TextView makeText(String text, float sp, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sp);
        if (bold) tv.setTypeface(tv.getTypeface(), Typeface.BOLD);
        return tv;
    }

    private Switch makeSwitch(String label, boolean initial, android.widget.CompoundButton.OnCheckedChangeListener listener) {
        Switch sw = new Switch(this);
        sw.setText(label);
        sw.setTextSize(12);
        sw.setChecked(initial);
        sw.setGravity(Gravity.CENTER_VERTICAL);
        sw.setPadding(0, dp(4), 0, dp(4));
        sw.setOnCheckedChangeListener(listener);
        return sw;
    }

    private int dp(int v) {
        return Math.round(v * mD);
    }
}
