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
    private UiTheme mT;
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

    private LinearLayout mHealthRows;
    private TextView mHealthMeta;
    private Switch mHealthPowerSwitch;
    private Switch mHealthMobSwitch;
    private boolean mSuppressToggleCb = false;
    private boolean mHealthRebootPending = false;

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
        mT = new UiTheme(this);
        mD = mT.d;

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setFitsSystemWindows(true);
        scroll.setBackgroundColor(mT.bg);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(12), dp(12), dp(28));
        scroll.addView(root);

        LinearLayout headerRow = new LinearLayout(this);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);

        LinearLayout nameRow = new LinearLayout(this);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = makeText("F22 Toolkit", 18, true);
        nameRow.addView(title);
        TextView verBadge = makeBadge("v2.9", mT.accent, mT.accentSoft);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.setMargins(dp(6), 0, 0, 0);
        nameRow.addView(verBadge, vlp);
        titleCol.addView(nameRow);

        TextView sub = makeMuted("Plug-and-play DumberOS controls", 10);
        sub.setPadding(0, dp(1), 0, 0);
        titleCol.addView(sub);
        headerRow.addView(titleCol, new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button modBtn = makeTonalButton("Modules", v -> showModulesDialog());
        modBtn.setTextSize(10.5f);
        modBtn.setPadding(dp(12), dp(7), dp(12), dp(7));
        headerRow.addView(modBtn);
        headerRow.setPadding(dp(2), 0, dp(2), dp(10));
        root.addView(headerRow);

        // Segmented pill tab bar (tabs auto-hide when no modules in them are enabled)
        mTabBar = new LinearLayout(this);
        mTabBar.setOrientation(LinearLayout.HORIZONTAL);
        mTabBar.setPadding(dp(3), dp(3), dp(3), dp(3));
        mTabBar.setBackground(mT.rounded(mT.surfaceAlt, 12, mT.border, 1f));
        LinearLayout.LayoutParams tabBarLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tabBarLp.setMargins(0, 0, 0, dp(10));
        String[] tabNames = {"Controls", "Apps", "Data", "System"};
        mTabButtons = new Button[tabNames.length];
        for (int i = 0; i < tabNames.length; i++) {
            final int idx = i;
            Button tb = makeFlatButton(tabNames[i], v -> selectTab(idx));
            tb.setTextSize(10.5f);
            tb.setSingleLine(true);
            tb.setPadding(dp(4), dp(7), dp(4), dp(7));
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            mTabBar.addView(tb, tlp);
            mTabButtons[i] = tb;
        }
        root.addView(mTabBar, tabBarLp);

        mEmptyStateCard = makeCard();
        mEmptyStateCard.addView(makeSectionTitle("No modules enabled yet"));
        TextView emptyTip = makeMuted(
                "Everything starts OFF on a fresh install — zero sensors, overlays, or router sync running. Pick only the modules you want.\n\nBasic features work without root. Flash the F22 Toolkit Magisk zip for [Magisk] features.",
                10.5f);
        emptyTip.setPadding(0, 0, 0, dp(10));
        mEmptyStateCard.addView(emptyTip);
        mEmptyStateCard.addView(makePrimaryButton("Choose modules…", v -> showModulesDialog()));
        Button presetEmptyBtn = makeOutlineButton("Apply preset…", v -> showPresetsDialog());
        addTopMargin(presetEmptyBtn, 6);
        mEmptyStateCard.addView(presetEmptyBtn);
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
        mStatusService = makeBadge("", mT.ok, mT.okSoft);
        mStatusWrite = makeBadge("", mT.ok, mT.okSoft);
        mStatusDaemon = makeBadge("", mT.ok, mT.okSoft);
        statusCard.addView(makeStatusRow("Accessibility service", mStatusService));
        statusCard.addView(makeDivider());
        statusCard.addView(makeStatusRow("Modify settings", mStatusWrite));
        statusCard.addView(makeDivider());
        statusCard.addView(makeStatusRow("Edge monitor daemon", mStatusDaemon));
        mStatusMagiskNote = makeMagiskNote("Edge monitor not connected. Basic features still work; flash the F22 Toolkit Magisk zip for zero-interference edge-back, corner swipe, auto zoom-out, and System Health.");
        statusCard.addView(mStatusMagiskNote);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        btnRow.setPadding(0, dp(10), 0, 0);
        Button a11yBtn = makeOutlineButton("Accessibility", v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        bLp.setMargins(0, 0, dp(4), 0);
        btnRow.addView(a11yBtn, bLp);

        Button writeBtn = makeOutlineButton("Write perm", v -> startActivity(new Intent(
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
        trackBg.setColor(mT.surfaceAlt);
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

        mQuotaDetail = makeText("", 10.5f, false);
        mQuotaDetail.setTextColor(mT.textSecondary);
        quotaCard.addView(mQuotaDetail);
        mQuotaMeta = makeMuted("", 9.5f);
        mQuotaMeta.setPadding(0, dp(2), 0, dp(8));
        quotaCard.addView(mQuotaMeta);

        LinearLayout qBtnRow = new LinearLayout(this);
        qBtnRow.setOrientation(LinearLayout.HORIZONTAL);
        mQuotaSyncBtn = makePrimaryButton("Sync now", v -> {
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
        TextView qTip = makeMuted("Counts only cellular data on this phone (never WE826 Wi-Fi). Add the \"100 GB Data\" Quick Settings tile for one-tap checks.", 9.5f);
        qTip.setPadding(0, dp(3), 0, 0);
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
        mStatusProtected.setTextColor(mT.textSecondary);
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
        TextView lockTip = makeMuted("Tip: uncheck \"Protected\" in Launcher3 (keep Hidden if desired) for a single prompt everywhere.", 9.5f);
        lockTip.setPadding(0, dp(3), 0, 0);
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
        mStatusAutoZoom.setTextColor(mT.textSecondary);
        mStatusAutoZoom.setPadding(0, dp(2), 0, dp(4));
        zoomCard.addView(mStatusAutoZoom);
        zoomCard.addView(makeButton("Choose zoomed-out apps…", v -> showAutoZoomAppsPicker()));
        mAutoZoomDpiBtn = makeButton("", v -> showAutoZoomDpiPicker());
        zoomCard.addView(mAutoZoomDpiBtn);
        TextView zoomTip = makeMuted("Switches display density cleanly while selected apps are open (keeps font scale 1.28× and restores 320 dpi on exit).", 9.5f);
        zoomTip.setPadding(0, dp(3), 0, 0);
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

        mHealthPowerSwitch = makeSwitch("Red Power key locks directly", false, (b, checked) -> {
            if (mSuppressToggleCb) return;
            Intent it = new Intent(Prefs.ACTION_SET_POWER_ACTION).setPackage(getPackageName());
            it.putExtra(Prefs.EXTRA_VALUE_INT, checked ? 0 : 1);
            sendBroadcast(it);
            mHandler.postDelayed(this::refreshHealthCard, 700);
        });
        sysToggleCard.addView(mHealthPowerSwitch);
        TextView pwrSub = makeMuted("Off = goes Home first (DumberOS default)", 9.5f);
        pwrSub.setPadding(0, 0, 0, dp(6));
        sysToggleCard.addView(pwrSub);
        sysToggleCard.addView(makeDivider());

        mHealthMobSwitch = makeSwitch("Mobile data always on", false, (b, checked) -> {
            if (mSuppressToggleCb) return;
            Intent it = new Intent(Prefs.ACTION_SET_MOBILE_ALWAYS_ON).setPackage(getPackageName());
            it.putExtra(Prefs.EXTRA_VALUE_INT, checked ? 1 : 0);
            sendBroadcast(it);
            mHandler.postDelayed(this::refreshHealthCard, 700);
        });
        sysToggleCard.addView(mHealthMobSwitch);
        TextView mobSub = makeMuted("Keep OFF for best standby battery life", 9.5f);
        sysToggleCard.addView(mobSub);
        mTabSystem.addView(sysToggleCard);

        LinearLayout healthCard = makeCard();
        mCardHealth = healthCard;
        healthCard.addView(makeSectionTitle("System Fixes Health"));
        TextView healthSub = makeMuted(
                "Green = working. Module switches need a reboot; emergency alert voice applies right away.", 9.5f);
        healthSub.setPadding(0, 0, 0, dp(4));
        healthCard.addView(healthSub);
        mHealthRows = new LinearLayout(this);
        mHealthRows.setOrientation(LinearLayout.VERTICAL);
        healthCard.addView(mHealthRows);
        mHealthMeta = makeMuted("", 9.5f);
        mHealthMeta.setPadding(0, dp(6), 0, dp(8));
        healthCard.addView(mHealthMeta);

        healthCard.addView(makePrimaryButton("Check now", v -> requestHealthCheck()));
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
        final java.util.Set<String> selected = new java.util.LinkedHashSet<>(ToolkitModules.getEnabled(this));
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(mT.surface);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(12), dp(6), dp(12), dp(4));
        sv.addView(list);

        for (int i = 0; i < ToolkitModules.ALL.length; i++) {
            final ToolkitModules.ModuleDef m = ToolkitModules.ALL[i];
            if (i > 0) list.addView(makeDivider());

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(7), 0, dp(7));

            LinearLayout textCol = new LinearLayout(this);
            textCol.setOrientation(LinearLayout.VERTICAL);

            TextView lbl = makeText(m.label, 11.5f, true);
            lbl.setSingleLine(true);
            lbl.setEllipsize(android.text.TextUtils.TruncateAt.END);
            textCol.addView(lbl);

            LinearLayout subLine = new LinearLayout(this);
            subLine.setOrientation(LinearLayout.HORIZONTAL);
            subLine.setGravity(Gravity.CENTER_VERTICAL);
            subLine.setPadding(0, dp(2), dp(6), 0);
            TextView badge = m.needsMagisk
                    ? makeBadge("Magisk", mT.warn, mT.warnSoft)
                    : (m.magiskNote.startsWith("No root")
                            ? makeBadge("No root", mT.ok, mT.okSoft)
                            : makeBadge("Optional", mT.accent, mT.accentSoft));
            badge.setSingleLine(true);
            badge.setTextSize(8.5f);
            badge.setPadding(dp(5), dp(1), dp(5), dp(1));
            subLine.addView(badge);

            TextView sum = makeMuted(m.summary, 9.2f);
            sum.setPadding(dp(5), 0, 0, 0);
            subLine.addView(sum, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            textCol.addView(subLine);

            row.addView(textCol, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            final Switch sw = new Switch(this);
            sw.setChecked(selected.contains(m.id));
            sw.setOnCheckedChangeListener((b, isChecked) -> {
                if (isChecked) selected.add(m.id); else selected.remove(m.id);
            });
            row.addView(sw);
            row.setOnClickListener(v -> sw.toggle());
            list.addView(row);
        }

        new AlertDialog.Builder(this)
                .setTitle("Manage modules")
                .setView(sv)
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
                String label = e.digit + " \u2192 \u2068" + e.name + "\u2069"
                        + (e.name.equals(e.number) ? "" : " (\u2066" + e.number + "\u2069)");
                Button row = makeButton(label, v -> showSpeedDialActionPicker(e.digit, e));
                row.setTextDirection(android.view.View.TEXT_DIRECTION_LTR);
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

        EditText etNum = makeEditText("Phone number", curNum, InputType.TYPE_CLASS_PHONE);
        box.addView(etNum);

        TextView nameLbl = makeText("Label (optional)", 10.5f, true);
        nameLbl.setPadding(0, dp(8), 0, dp(3));
        box.addView(nameLbl);
        EditText etName = makeEditText("Optional label", curName, InputType.TYPE_CLASS_TEXT);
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
        styleBadge(mStatusService, svc ? "Active" : "Disabled",
                svc ? mT.ok : mT.bad, svc ? mT.okSoft : mT.badSoft);
        styleBadge(mStatusWrite, canWrite ? "Granted" : "Missing",
                canWrite ? mT.ok : mT.warn, canWrite ? mT.okSoft : mT.warnSoft);
        styleBadge(mStatusDaemon, daemon ? "Connected" : "Offline",
                daemon ? mT.ok : mT.warn, daemon ? mT.okSoft : mT.warnSoft);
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
            boolean active = (i == idx);
            Button tb = mTabButtons[i];
            tb.setBackground(active
                    ? mT.rounded(mT.accent, 9, android.graphics.Color.TRANSPARENT, 0f)
                    : null);
            tb.setTextColor(active ? mT.accentText : mT.textSecondary);
            tb.setTypeface(null, active ? Typeface.BOLD : Typeface.NORMAL);
            tb.setAlpha(1.0f);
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
        if (mHealthRows != null && !SystemHealthHelper.getSnapshot().valid) {
            mHealthRows.removeAllViews();
            mHealthRows.addView(makeMuted("Checking live patches & Doze…", 10.5f));
        }
        sendBroadcast(new Intent(Prefs.ACTION_HEALTH_QUERY).setPackage(getPackageName()));
        mHandler.postDelayed(this::refreshHealthCard, 900);
        mHandler.postDelayed(this::refreshHealthCard, 2200);
    }

    private void refreshHealthCard() {
        if (mHealthRows == null) return;
        SystemHealthHelper.Snapshot s = SystemHealthHelper.getSnapshot();
        mHealthRows.removeAllViews();
        if (!s.valid) {
            mHealthRows.addView(makeMuted("Open System tab or tap Check now to inspect live patches & Doze.", 10.5f));
            mHealthMeta.setText("");
            return;
        }

        mSuppressToggleCb = true;
        if (mHealthPowerSwitch != null) mHealthPowerSwitch.setChecked(s.powerButtonAction == 0);
        if (mHealthMobSwitch != null) mHealthMobSwitch.setChecked(s.mobileDataAlwaysOn == 1);
        mSuppressToggleCb = false;

        addHealthToggleRow(SystemHealthHelper.MOD_BPF,
                "Data usage & stats fix",
                "Fixes 0 MB mobile data usage & kernel log errors",
                s.connectivitySha.startsWith(SystemHealthHelper.SHA_CONNECTIVITY_V2) ? "Active (v2.0)"
                        : (s.connectivitySha.startsWith(SystemHealthHelper.SHA_CONNECTIVITY_V1) ? "Outdated (v1.0)" : "Not active"),
                s.connectivitySha.startsWith(SystemHealthHelper.SHA_CONNECTIVITY_V2) ? 0
                        : (s.connectivitySha.startsWith(SystemHealthHelper.SHA_CONNECTIVITY_V1) ? 1 : 2), s);
        addHealthToggleRow(SystemHealthHelper.MOD_SERVICES,
                "In-call Power lock & zoom",
                "Red Power key locks during calls instead of hanging up",
                s.servicesSha.startsWith(SystemHealthHelper.SHA_SERVICES_V2) ? "Active (v2.0)"
                        : (s.servicesSha.startsWith(SystemHealthHelper.SHA_SERVICES_V1) ? "Outdated (v1.0)" : "Not active"),
                s.servicesSha.startsWith(SystemHealthHelper.SHA_SERVICES_V2) ? 0
                        : (s.servicesSha.startsWith(SystemHealthHelper.SHA_SERVICES_V1) ? 1 : 2), s);
        addHealthToggleRow(SystemHealthHelper.MOD_DOZE,
                "Standby battery saver (Doze)",
                "Re-enables deep sleep to reduce screen-off drain",
                s.dozeOverlayHidden ? (s.dozeDeepEnabled ? "Active · Deep sleep" : "Active") : "Not active",
                s.dozeOverlayHidden ? 0 : 2, s);
        addHealthToggleRow(SystemHealthHelper.MOD_SENSORS,
                "Hide broken sensors",
                "Hides missing gyro/compass sensors that read zero",
                s.sensorsSha.startsWith(SystemHealthHelper.SHA_SENSORS_V1) ? "Active (v1.0)" : "Not active",
                s.sensorsSha.startsWith(SystemHealthHelper.SHA_SENSORS_V1) ? 0 : 1, s);
        addHealthToggleRow(SystemHealthHelper.MOD_DIALER,
                "Dialer, SMS & call recording",
                "Adds Record button, louder speaker & LineageOS apps",
                s.audioPolicySha.startsWith(SystemHealthHelper.SHA_AUDIOPOLICY_V11)
                        ? (s.incall2Rows ? "Active (v1.1 · 2-row)" : "Active (v1.1)") : "Not active",
                s.audioPolicySha.startsWith(SystemHealthHelper.SHA_AUDIOPOLICY_V11) ? 0 : 1, s);
        addHealthToggleRow(SystemHealthHelper.MOD_WIFI_MAC_RAND,
                "Wi-Fi MAC randomization",
                "Stops random Wi-Fi disconnects & enables Privacy picker",
                s.wifiMacRand ? "Active (v1.0)" : "Off",
                s.wifiMacRand ? 0 : 1, s);
        addHealthActionSwitchRow(
                "Mute emergency alert voice",
                "Silences spoken TTS on alert popups (live toggle)",
                s.alertSpeechMuted ? (s.alertSpeechPersist ? "Muted · persists" : "Muted") : "Speaking",
                s.alertSpeechMuted ? 0 : 1,
                s.alertSpeechMuted,
                (btn, checked) -> {
                    Intent it = new Intent(Prefs.ACTION_SET_ALERT_SPEECH_MUTE).setPackage(getPackageName());
                    it.putExtra(Prefs.EXTRA_ENABLED_BOOL, checked);
                    sendBroadcast(it);
                    mHandler.postDelayed(this::refreshHealthCard, 900);
                    mHandler.postDelayed(this::refreshHealthCard, 2200);
                });

        String meta = "Checked " + DataQuotaManager.fmtAgo(s.checkedAtMs);
        if (mHealthRebootPending) {
            meta += " · Reboot to apply module changes";
        }
        mHealthMeta.setText(meta);
    }

    private void addHealthToggleRow(String moduleId, String name, String summary,
                                    String liveBadgeText, int liveLevel,
                                    SystemHealthHelper.Snapshot s) {
        if (mHealthRows.getChildCount() > 0) {
            mHealthRows.addView(makeDivider());
        }
        String modState = s.moduleState(moduleId);
        boolean installed = !"missing".equals(modState);
        boolean enabled = "on".equals(modState);

        String badgeText = liveBadgeText;
        int level = liveLevel;
        String desc = summary;
        if (!installed) {
            if (liveLevel != 0) {
                badgeText = "Not installed";
                level = 1;
            }
            desc = summary + " (flash Magisk module to toggle)";
        } else if (!enabled) {
            badgeText = liveLevel == 0 ? "Turned off · reboot" : "Turned off";
            level = 1;
        }
        int fg = level == 0 ? mT.ok : (level == 1 ? mT.warn : mT.bad);
        int bg = level == 0 ? mT.okSoft : (level == 1 ? mT.warnSoft : mT.badSoft);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(4));

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        left.setLayoutParams(llp);

        TextView tv = new TextView(this);
        tv.setText(name);
        tv.setTextSize(10.5f);
        tv.setTextColor(mT.textPrimary);
        left.addView(tv);

        TextView sub = makeMuted(desc, 9.0f);
        sub.setPadding(0, dp(1), dp(6), 0);
        left.addView(sub);

        TextView badge = makeBadge(badgeText, fg, bg);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(3);
        badge.setLayoutParams(blp);
        left.addView(badge);

        row.addView(left);

        if (installed) {
            Switch sw = new Switch(this);
            sw.setChecked(enabled);
            sw.setShowText(false);
            sw.setOnCheckedChangeListener((b, checked) -> {
                if (mSuppressToggleCb) return;
                mHealthRebootPending = true;
                Intent it = new Intent(Prefs.ACTION_SET_MAGISK_MODULE).setPackage(getPackageName());
                it.putExtra(Prefs.EXTRA_MODULE_ID, moduleId);
                it.putExtra(Prefs.EXTRA_ENABLED_BOOL, checked);
                sendBroadcast(it);
                mHandler.postDelayed(this::refreshHealthCard, 600);
            });
            row.addView(sw);
        }

        mHealthRows.addView(row);
    }

    private void addHealthActionSwitchRow(String name, String summary, String badgeText, int level,
                                          boolean checked, android.widget.CompoundButton.OnCheckedChangeListener listener) {
        if (mHealthRows.getChildCount() > 0) {
            mHealthRows.addView(makeDivider());
        }
        int fg = level == 0 ? mT.ok : (level == 1 ? mT.warn : mT.bad);
        int bg = level == 0 ? mT.okSoft : (level == 1 ? mT.warnSoft : mT.badSoft);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(4));

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        left.setLayoutParams(llp);

        TextView tv = new TextView(this);
        tv.setText(name);
        tv.setTextSize(10.5f);
        tv.setTextColor(mT.textPrimary);
        left.addView(tv);

        TextView sub = makeMuted(summary, 9.0f);
        sub.setPadding(0, dp(1), dp(6), 0);
        left.addView(sub);

        TextView badge = makeBadge(badgeText, fg, bg);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        blp.topMargin = dp(3);
        badge.setLayoutParams(blp);
        left.addView(badge);

        row.addView(left);

        Switch sw = new Switch(this);
        sw.setChecked(checked);
        sw.setShowText(false);
        sw.setOnCheckedChangeListener((b, isChecked) -> {
            if (mSuppressToggleCb) return;
            listener.onCheckedChanged(b, isChecked);
        });
        row.addView(sw);

        mHealthRows.addView(row);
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
            final int color = s.pct >= 90.0 ? mT.bad : (s.pct >= 70.0 ? mT.warn : mT.ok);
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

        box.addView(makeText("Router endpoint URL", 10.5f, true));
        EditText urlEt = makeEditText("http://192.168.1.1/cgi-bin/sim-quota",
                Prefs.getQuotaRouterUrl(this),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        addTopMargin(urlEt, 3);
        box.addView(urlEt);

        TextView tokLbl = makeText("Optional token (/etc/sim_quota.token)", 10.5f, true);
        tokLbl.setPadding(0, dp(10), 0, dp(3));
        box.addView(tokLbl);
        EditText tokEt = makeEditText("Leave blank if not set",
                Prefs.getQuotaToken(this),
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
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
        return makeOutlineButton(text, listener);
    }

    private Button makePrimaryButton(String text, android.view.View.OnClickListener listener) {
        Button b = makeFlatButton(text, listener);
        b.setBackground(mT.rippleRounded(mT.accent, 10, android.graphics.Color.TRANSPARENT, 0f));
        b.setTextColor(mT.accentText);
        b.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(3), 0, dp(3));
        b.setLayoutParams(lp);
        return b;
    }

    private Button makeTonalButton(String text, android.view.View.OnClickListener listener) {
        Button b = makeFlatButton(text, listener);
        b.setBackground(mT.rippleRounded(mT.accentSoft, 10, android.graphics.Color.TRANSPARENT, 0f));
        b.setTextColor(mT.accent);
        b.setTypeface(null, Typeface.BOLD);
        return b;
    }

    private Button makeOutlineButton(String text, android.view.View.OnClickListener listener) {
        Button b = makeFlatButton(text, listener);
        b.setBackground(mT.rippleRounded(mT.surfaceAlt, 10, mT.border, 1f));
        b.setTextColor(mT.textPrimary);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(3), 0, dp(3));
        b.setLayoutParams(lp);
        return b;
    }

    private Button makeFlatButton(String text, android.view.View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(11);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setStateListAnimator(null);
        b.setPadding(dp(12), dp(9), dp(12), dp(9));
        b.setOnClickListener(listener);
        return b;
    }

    private LinearLayout makeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(13), dp(11), dp(13), dp(11));
        card.setBackground(mT.rounded(mT.surface, 14, mT.border, 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(10));
        card.setLayoutParams(lp);
        return card;
    }

    private LinearLayout makeStatusRow(String label, TextView badge) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(5), 0, dp(5));
        TextView tv = makeText(label, 11, false);
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(badge);
        return row;
    }

    private TextView makeBadge(String text, int fg, int bg) {
        TextView tv = new TextView(this);
        tv.setTextSize(9.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(dp(7), dp(2), dp(7), dp(2));
        styleBadge(tv, text, fg, bg);
        return tv;
    }

    private void styleBadge(TextView tv, String text, int fg, int bg) {
        tv.setText(text);
        tv.setTextColor(fg);
        tv.setBackground(mT.rounded(bg, 99, android.graphics.Color.TRANSPARENT, 0f));
    }

    private android.view.View makeDivider() {
        android.view.View v = new android.view.View(this);
        v.setBackgroundColor(mT.divider);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
        return v;
    }

    private void addTopMargin(android.view.View v, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(topDp), 0, 0);
        v.setLayoutParams(lp);
    }

    private EditText makeEditText(String hint, String value, int inputType) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setText(value);
        et.setTextSize(12);
        et.setTextColor(mT.textPrimary);
        et.setHintTextColor(mT.textSecondary);
        et.setSingleLine(true);
        et.setInputType(inputType);
        et.setBackground(mT.rounded(mT.surfaceAlt, 8, mT.border, 1f));
        et.setPadding(dp(10), dp(8), dp(10), dp(8));
        return et;
    }

    private TextView makeMagiskNote(String text) {
        TextView tv = makeText(text, 9.5f, true);
        tv.setTextColor(mT.warn);
        tv.setBackground(mT.rounded(mT.warnSoft, 8, android.graphics.Color.TRANSPARENT, 0f));
        tv.setPadding(dp(8), dp(6), dp(8), dp(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(2), 0, dp(6));
        tv.setLayoutParams(lp);
        tv.setVisibility(android.view.View.GONE);
        return tv;
    }

    private TextView makeSectionTitle(String text) {
        TextView tv = makeText(text, 12.5f, true);
        tv.setTextColor(mT.textPrimary);
        tv.setPadding(0, 0, 0, dp(6));
        return tv;
    }

    private TextView makeMuted(String text, float sp) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sp);
        tv.setTextColor(mT.textSecondary);
        return tv;
    }

    private TextView makeText(String text, float sp, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(sp);
        tv.setTextColor(mT.textPrimary);
        if (bold) tv.setTypeface(null, Typeface.BOLD);
        return tv;
    }

    private Switch makeSwitch(String label, boolean initial, android.widget.CompoundButton.OnCheckedChangeListener listener) {
        Switch sw = new Switch(this);
        sw.setText(label);
        sw.setTextSize(11.5f);
        sw.setTextColor(mT.textPrimary);
        sw.setChecked(initial);
        sw.setGravity(Gravity.CENTER_VERTICAL);
        sw.setPadding(0, dp(5), 0, dp(5));
        sw.setOnCheckedChangeListener(listener);
        return sw;
    }

    private int dp(int v) {
        return Math.round(v * mD);
    }
}
