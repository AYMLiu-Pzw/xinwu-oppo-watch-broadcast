package com.heartfloat.broadcast;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.net.Uri;
import android.os.Build;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class MainActivity extends Activity {
    private static final int PERMISSION_REQUEST = 42;

    private TextView statusTitle;
    private TextView bpmText;
    private TextView errorText;
    private TextView batteryText;
    private Button actionButton;
    private Button keepAliveButton;
    private View statusDot;
    private LinearLayout batteryRow;
    private BatteryGlyphView batteryGlyph;
    private ScrollView mainPage;
    private ScrollView diagnosticsPage;
    private TextView diagnosticSummary;
    private DiagnosticRow systemDiagnostic;
    private DiagnosticRow sensorDiagnostic;
    private DiagnosticRow permissionDiagnostic;
    private DiagnosticRow gattDiagnostic;
    private DiagnosticRow broadcastDiagnostic;
    private DiagnosticRow backgroundDiagnostic;
    private boolean diagnosticsVisible;
    private float mainSwipeDownX;
    private float mainSwipeDownY;
    private boolean mainSwipeTriggered;
    private long lastBatteryCheckAt;
    private int lastBatteryLevel = -1;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refreshRunnable = new Runnable() {
        @Override
        public void run() {
            renderState(BroadcastState.get());
            handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.rgb(13, 14, 17));
        getWindow().setNavigationBarColor(Color.rgb(13, 14, 17));
        setContentView(buildContent());
        if (RunPreference.isDesiredRunning(this) && missingRequiredPermissions().length == 0) {
            RunPreference.markOpenedByUser(this);
            startBroadcastService();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(refreshRunnable);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(refreshRunnable);
        super.onPause();
    }

    private View buildContent() {
        FrameLayout pages = new FrameLayout(this);
        pages.setBackground(
            new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[] {Color.rgb(24, 20, 25), Color.rgb(9, 9, 11)}
            )
        );

        ScrollView scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);
        scrollView.setBackgroundColor(Color.TRANSPARENT);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(12), dp(18), dp(12), dp(16));
        scrollView.addView(
            root,
            new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT,
                ScrollView.LayoutParams.WRAP_CONTENT
            )
        );

        LinearLayout controlRow = new LinearLayout(this);
        controlRow.setOrientation(LinearLayout.HORIZONTAL);
        controlRow.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(
            controlRow,
            new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        );

        LinearLayout statusGroup = new LinearLayout(this);
        statusGroup.setOrientation(LinearLayout.HORIZONTAL);
        statusGroup.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams statusGroupParams = new LinearLayout.LayoutParams(
            0,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            1f
        );
        controlRow.addView(statusGroup, statusGroupParams);

        statusDot = new View(this);
        statusDot.setBackground(rounded(Color.rgb(116, 109, 118), 99, Color.TRANSPARENT));
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dp(6), dp(6));
        dotParams.rightMargin = dp(8);
        statusGroup.addView(statusDot, dotParams);

        statusTitle = new TextView(this);
        statusTitle.setTextColor(Color.rgb(203, 196, 204));
        statusTitle.setTextSize(13);
        statusTitle.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        statusTitle.setIncludeFontPadding(false);
        statusGroup.addView(statusTitle);

        actionButton = minimalButton("开始", true);
        actionButton.setContentDescription("开始广播");
        actionButton.setOnClickListener(view -> onActionPressed());
        controlRow.addView(
            actionButton,
            new LinearLayout.LayoutParams(
                dp(78),
                dp(36)
            )
        );

        LinearLayout readingGroup = new LinearLayout(this);
        readingGroup.setOrientation(LinearLayout.HORIZONTAL);
        readingGroup.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams readingParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        readingParams.topMargin = dp(26);
        readingParams.leftMargin = dp(8);
        readingParams.rightMargin = dp(12);
        root.addView(readingGroup, readingParams);

        ImageView mark = new ImageView(this);
        mark.setImageResource(R.drawable.xinwu_mark);
        mark.setContentDescription("心坞");
        mark.setAdjustViewBounds(true);
        mark.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams markParams = new LinearLayout.LayoutParams(dp(56), dp(56));
        markParams.rightMargin = dp(12);
        readingGroup.addView(mark, markParams);

        LinearLayout valueGroup = new LinearLayout(this);
        valueGroup.setOrientation(LinearLayout.VERTICAL);
        valueGroup.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.CENTER_VERTICAL);
        readingGroup.addView(
            valueGroup,
            new LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            )
        );

        bpmText = new TextView(this);
        bpmText.setTextColor(Color.rgb(246, 241, 237));
        bpmText.setTextSize(62);
        bpmText.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        bpmText.setGravity(Gravity.CENTER_HORIZONTAL);
        bpmText.setIncludeFontPadding(false);
        bpmText.setLetterSpacing(-0.02f);
        bpmText.setSingleLine(true);
        bpmText.setAutoSizeTextTypeUniformWithConfiguration(
            44,
            62,
            1,
            TypedValue.COMPLEX_UNIT_SP
        );
        bpmText.setText("-\u2009-");
        valueGroup.addView(
            bpmText,
            new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        );

        TextView bpmUnit = new TextView(this);
        bpmUnit.setText(R.string.bpm_unit);
        bpmUnit.setTextColor(Color.rgb(137, 129, 138));
        bpmUnit.setTextSize(10);
        bpmUnit.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        bpmUnit.setLetterSpacing(0.12f);
        bpmUnit.setGravity(Gravity.CENTER_HORIZONTAL);
        bpmUnit.setPadding(0, dp(2), 0, 0);
        valueGroup.addView(
            bpmUnit,
            new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        );

        batteryRow = new LinearLayout(this);
        batteryRow.setOrientation(LinearLayout.HORIZONTAL);
        batteryRow.setGravity(Gravity.CENTER);
        batteryRow.setVisibility(View.GONE);
        LinearLayout.LayoutParams batteryRowParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        batteryRowParams.topMargin = dp(18);
        root.addView(batteryRow, batteryRowParams);

        batteryGlyph = new BatteryGlyphView(this);
        LinearLayout.LayoutParams batteryGlyphParams = new LinearLayout.LayoutParams(dp(22), dp(12));
        batteryGlyphParams.rightMargin = dp(8);
        batteryRow.addView(batteryGlyph, batteryGlyphParams);

        batteryText = new TextView(this);
        batteryText.setTextColor(Color.rgb(151, 143, 152));
        batteryText.setTextSize(10);
        batteryText.setIncludeFontPadding(false);
        batteryRow.addView(batteryText);

        errorText = new TextView(this);
        errorText.setTextColor(Color.rgb(255, 142, 154));
        errorText.setTextSize(10.5f);
        errorText.setGravity(Gravity.CENTER);
        errorText.setMaxLines(2);
        errorText.setVisibility(View.GONE);
        LinearLayout.LayoutParams errorParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        errorParams.topMargin = dp(12);
        root.addView(errorText, errorParams);

        keepAliveButton = minimalButton("后台保护", false);
        keepAliveButton.setTextSize(11);
        keepAliveButton.setOnClickListener(view -> openBatteryProtection());
        LinearLayout.LayoutParams keepAliveParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(36)
        );
        keepAliveParams.topMargin = dp(26);
        root.addView(keepAliveButton, keepAliveParams);

        TextView compatibilityHint = new TextView(this);
        compatibilityHint.setText("点击查看兼容性");
        compatibilityHint.setTextColor(Color.rgb(133, 124, 134));
        compatibilityHint.setTextSize(9.5f);
        compatibilityHint.setGravity(Gravity.CENTER);
        compatibilityHint.setIncludeFontPadding(false);
        compatibilityHint.setPadding(dp(10), dp(8), dp(10), dp(8));
        compatibilityHint.setContentDescription("点击查看兼容性");
        compatibilityHint.setOnClickListener(view -> showDiagnostics());
        LinearLayout.LayoutParams hintParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        hintParams.topMargin = dp(8);
        root.addView(compatibilityHint, hintParams);

        mainPage = scrollView;
        diagnosticsPage = buildDiagnosticsPage();
        pages.addView(
            scrollView,
            new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        );
        pages.addView(
            diagnosticsPage,
            new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        );
        pages.addOnLayoutChangeListener(
            (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) ->
                applyMainPageGestureExclusion(view)
        );

        return pages;
    }

    private ScrollView buildDiagnosticsPage() {
        ScrollView scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);
        scrollView.setBackgroundColor(Color.TRANSPARENT);
        scrollView.setVisibility(View.GONE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(16), dp(14), dp(18));
        scrollView.addView(
            root,
            new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT,
                ScrollView.LayoutParams.WRAP_CONTENT
            )
        );

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(
            header,
            new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        );

        Button back = minimalButton("返回", false);
        back.setContentDescription("返回广播主界面");
        back.setOnClickListener(view -> hideDiagnostics());
        header.addView(
            back,
            new LinearLayout.LayoutParams(dp(58), dp(34))
        );

        TextView title = new TextView(this);
        title.setText("兼容性自检");
        title.setTextColor(Color.rgb(238, 231, 238));
        title.setTextSize(16);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setIncludeFontPadding(false);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
            0,
            LinearLayout.LayoutParams.WRAP_CONTENT,
            1f
        );
        titleParams.leftMargin = dp(12);
        header.addView(title, titleParams);

        TextView introduction = new TextView(this);
        introduction.setText("检查手表是否具备标准心率广播条件");
        introduction.setTextColor(Color.rgb(153, 144, 153));
        introduction.setTextSize(9.5f);
        introduction.setIncludeFontPadding(false);
        LinearLayout.LayoutParams introductionParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        introductionParams.topMargin = dp(12);
        root.addView(introduction, introductionParams);

        diagnosticSummary = new TextView(this);
        diagnosticSummary.setTextColor(Color.rgb(229, 220, 225));
        diagnosticSummary.setTextSize(13);
        diagnosticSummary.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        diagnosticSummary.setIncludeFontPadding(false);
        LinearLayout.LayoutParams summaryParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        summaryParams.topMargin = dp(10);
        root.addView(diagnosticSummary, summaryParams);

        addDiagnosticDivider(root, 12);
        systemDiagnostic = addDiagnosticRow(
            root,
            "系统版本",
            "需要 Android 8.0 或更高版本"
        );
        sensorDiagnostic = addDiagnosticRow(
            root,
            "心率传感器",
            "TYPE_HEART_RATE：系统是否允许应用读取心率"
        );
        permissionDiagnostic = addDiagnosticRow(
            root,
            "心率权限",
            "允许本应用持续读取身体传感器"
        );
        gattDiagnostic = addDiagnosticRow(
            root,
            "心率数据服务",
            "GATT：电脑连接手表后读取心率的数据服务"
        );
        broadcastDiagnostic = addDiagnosticRow(
            root,
            "蓝牙广播",
            "让电脑能够搜索并连接这台手表"
        );
        backgroundDiagnostic = addDiagnosticRow(
            root,
            "后台运行",
            "帮助息屏后继续广播；仍需锁屏实测"
        );

        TextView note = new TextView(this);
        note.setText("自检结果用于判断是否值得尝试，不等同于厂商官方认证。");
        note.setTextColor(Color.rgb(129, 120, 130));
        note.setTextSize(9);
        note.setLineSpacing(0, 1.16f);
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        noteParams.topMargin = dp(12);
        root.addView(note, noteParams);
        return scrollView;
    }

    private void addDiagnosticDivider(LinearLayout parent, int topMarginDp) {
        View divider = new View(this);
        divider.setBackgroundColor(Color.rgb(47, 42, 48));
        LinearLayout.LayoutParams dividerParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(1)
        );
        dividerParams.topMargin = dp(topMarginDp);
        parent.addView(divider, dividerParams);
    }

    private DiagnosticRow addDiagnosticRow(
        LinearLayout parent,
        String title,
        String detail
    ) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(1), dp(8), dp(1), dp(8));

        LinearLayout titleLine = new LinearLayout(this);
        titleLine.setOrientation(LinearLayout.HORIZONTAL);
        titleLine.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(
            titleLine,
            new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        );

        View dot = new View(this);
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dp(6), dp(6));
        dotParams.rightMargin = dp(8);
        titleLine.addView(dot, dotParams);

        TextView label = new TextView(this);
        label.setText(title);
        label.setTextColor(Color.rgb(218, 210, 218));
        label.setTextSize(11.5f);
        label.setIncludeFontPadding(false);
        titleLine.addView(
            label,
            new LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
            )
        );

        TextView value = new TextView(this);
        value.setTextColor(Color.rgb(173, 164, 174));
        value.setTextSize(9.5f);
        value.setGravity(Gravity.END);
        value.setIncludeFontPadding(false);
        titleLine.addView(
            value,
            new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        );

        TextView detailText = new TextView(this);
        detailText.setText(detail);
        detailText.setTextColor(Color.rgb(132, 123, 133));
        detailText.setTextSize(9);
        detailText.setIncludeFontPadding(false);
        detailText.setPadding(dp(14), dp(3), 0, 0);
        row.addView(
            detailText,
            new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        );

        parent.addView(
            row,
            new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        );
        addDiagnosticDivider(parent, 0);
        return new DiagnosticRow(title, row, dot, value);
    }

    private Button minimalButton(String text, boolean primary) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(primary ? 12 : 11);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setPadding(dp(12), 0, dp(12), 0);
        button.setElevation(0);
        button.setStateListAnimator(null);
        button.setTextColor(primary ? Color.WHITE : Color.rgb(190, 183, 191));
        button.setBackground(
            pressableSurface(
                primary ? Color.rgb(255, 110, 143) : Color.rgb(18, 17, 21),
                0,
                primary ? Color.TRANSPARENT : Color.rgb(55, 51, 58)
            )
        );
        return button;
    }

    private void onActionPressed() {
        BroadcastState.Snapshot state = BroadcastState.get();
        if (state.running) {
            startService(
                new Intent(this, HeartRateBroadcastService.class)
                    .setAction(HeartRateBroadcastService.ACTION_STOP)
            );
            return;
        }

        String[] missing = missingRuntimePermissions();
        if (missing.length > 0) {
            requestPermissions(missing, PERMISSION_REQUEST);
            return;
        }
        startBroadcastService();
    }

    private void startBroadcastService() {
        Intent intent = new Intent(this, HeartRateBroadcastService.class)
            .setAction(HeartRateBroadcastService.ACTION_START);
        startForegroundService(intent);
    }

    private String[] missingRuntimePermissions() {
        List<String> missing = new ArrayList<>();
        addIfMissing(missing, Manifest.permission.BODY_SENSORS);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            addIfMissing(missing, Manifest.permission.BLUETOOTH_CONNECT);
            addIfMissing(missing, Manifest.permission.BLUETOOTH_ADVERTISE);
        }
        if (Build.VERSION.SDK_INT >= 33) {
            addIfMissing(missing, Manifest.permission.POST_NOTIFICATIONS);
        }
        return missing.toArray(new String[0]);
    }

    private String[] missingRequiredPermissions() {
        List<String> missing = new ArrayList<>();
        addIfMissing(missing, Manifest.permission.BODY_SENSORS);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            addIfMissing(missing, Manifest.permission.BLUETOOTH_CONNECT);
            addIfMissing(missing, Manifest.permission.BLUETOOTH_ADVERTISE);
        }
        return missing.toArray(new String[0]);
    }

    private void addIfMissing(List<String> permissions, String permission) {
        if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
            permissions.add(permission);
        }
    }

    @Override
    public void onRequestPermissionsResult(
        int requestCode,
        String[] permissions,
        int[] grantResults
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == PERMISSION_REQUEST) {
            // Android 13 can run a foreground service even if the notification
            // permission was declined; do not make a visible notification a
            // prerequisite for heart-rate broadcasting.
            if (missingRequiredPermissions().length == 0) {
                startBroadcastService();
            } else {
                renderState(BroadcastState.get());
            }
        }
    }

    private void renderState(BroadcastState.Snapshot state) {
        boolean bluetoothReady = isBluetoothEnabled();
        boolean needsPermission = missingRequiredPermissions().length > 0;
        String status;
        int dotColor;
        if (needsPermission) {
            status = "需要权限";
            dotColor = Color.rgb(240, 184, 92);
        } else if (!bluetoothReady) {
            status = "请开启蓝牙";
            dotColor = Color.rgb(240, 112, 126);
        } else if (state.advertising) {
            if (state.subscribers > 0) {
                status = state.bpm > 0 ? "已连接" : "等待心率";
                dotColor = Color.rgb(96, 211, 148);
            } else {
                status = "等待连接";
                dotColor = Color.rgb(240, 184, 92);
            }
        } else if (state.running) {
            status = "正在启动";
            dotColor = Color.rgb(240, 184, 92);
        } else {
            status = "未开启";
            dotColor = Color.rgb(125, 118, 127);
        }

        statusTitle.setText(status);
        statusDot.setBackground(rounded(dotColor, 99, Color.TRANSPARENT));
        bpmText.setText(state.bpm > 0 ? String.valueOf(state.bpm) : "-\u2009-");
        actionButton.setText(
            needsPermission ? "授权" : state.running ? "停止" : "开始"
        );
        actionButton.setContentDescription(
            needsPermission ? "授予广播权限" : state.running ? "停止广播" : "开始广播"
        );
        actionButton.setTextColor(
            state.running ? Color.rgb(208, 201, 209) : Color.WHITE
        );
        actionButton.setBackground(
            pressableSurface(
                state.running ? Color.rgb(18, 17, 21) : Color.rgb(255, 110, 143),
                0,
                state.running ? Color.rgb(55, 51, 58) : Color.TRANSPARENT
            )
        );
        Drawable actionIcon = getDrawable(
            state.running ? R.drawable.ic_action_stop : R.drawable.ic_action_start
        );
        if (actionIcon != null) {
            actionIcon.setTint(
                state.running ? Color.rgb(255, 110, 143) : Color.WHITE
            );
            actionButton.setCompoundDrawablePadding(dp(6));
            actionButton.setCompoundDrawablesWithIntrinsicBounds(
                actionIcon,
                null,
                null,
                null
            );
        }

        int batteryLevel = readBatteryLevelForUi();
        if (batteryLevel >= 0) {
            String batteryLabel = getString(R.string.battery_level, batteryLevel);
            batteryRow.setVisibility(View.VISIBLE);
            batteryGlyph.setLevel(batteryLevel);
            batteryGlyph.setContentDescription(batteryLabel);
            batteryText.setText(batteryLabel);
        } else {
            batteryRow.setVisibility(View.GONE);
        }

        boolean batteryProtected = isBatteryOptimizationIgnored();
        keepAliveButton.setVisibility(batteryProtected ? View.GONE : View.VISIBLE);

        String error = state.error;
        if (needsPermission) {
            error = "";
        }
        errorText.setText(error);
        errorText.setVisibility(error.isEmpty() ? View.GONE : View.VISIBLE);
        if (diagnosticsVisible) {
            renderDiagnostics(state);
        }
    }

    private void showDiagnostics() {
        if (diagnosticsVisible) {
            return;
        }
        diagnosticsVisible = true;
        renderDiagnostics(BroadcastState.get());
        diagnosticsPage.setAlpha(0f);
        diagnosticsPage.setTranslationX(dp(18));
        diagnosticsPage.setVisibility(View.VISIBLE);
        diagnosticsPage
            .animate()
            .alpha(1f)
            .translationX(0f)
            .setDuration(180)
            .start();
        mainPage.animate().alpha(0f).setDuration(140).start();
    }

    private void hideDiagnostics() {
        if (!diagnosticsVisible) {
            return;
        }
        diagnosticsVisible = false;
        mainPage.setVisibility(View.VISIBLE);
        mainPage.animate().alpha(1f).setDuration(180).start();
        diagnosticsPage
            .animate()
            .alpha(0f)
            .translationX(dp(14))
            .setDuration(140)
            .withEndAction(() -> {
                if (!diagnosticsVisible) {
                    diagnosticsPage.setVisibility(View.GONE);
                }
            })
            .start();
    }

    @Override
    public void onBackPressed() {
        if (diagnosticsVisible) {
            hideDiagnostics();
            return;
        }
        super.onBackPressed();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                mainSwipeDownX = event.getRawX();
                mainSwipeDownY = event.getRawY();
                mainSwipeTriggered = false;
                break;
            case MotionEvent.ACTION_MOVE:
                float distanceX = event.getRawX() - mainSwipeDownX;
                float distanceY = Math.abs(event.getRawY() - mainSwipeDownY);
                if (!mainSwipeTriggered
                    && Math.abs(distanceX) > dp(26)
                    && Math.abs(distanceX) > distanceY * 1.2f) {
                    mainSwipeTriggered = true;
                    if (diagnosticsVisible) {
                        hideDiagnostics();
                    } else {
                        showDiagnostics();
                    }
                    return true;
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                mainSwipeTriggered = false;
                break;
            default:
                break;
        }
        return super.dispatchTouchEvent(event);
    }

    private void applyMainPageGestureExclusion(View page) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
            || page.getWidth() <= 0
            || page.getHeight() <= 0) {
            return;
        }
        int stripHeight = Math.min(page.getHeight(), dp(190));
        int stripTop = Math.max(0, (page.getHeight() - stripHeight) / 2);
        Rect exclusion = new Rect(
            0,
            stripTop,
            page.getWidth(),
            stripTop + stripHeight
        );
        page.setSystemGestureExclusionRects(Collections.singletonList(exclusion));
    }

    private void renderDiagnostics(BroadcastState.Snapshot state) {
        int blockers = 0;
        int pending = 0;

        setDiagnostic(
            systemDiagnostic,
            "Android " + Build.VERSION.RELEASE,
            Color.rgb(96, 211, 148)
        );

        boolean sensorAvailable = hasHeartRateSensor();
        setDiagnostic(
            sensorDiagnostic,
            sensorAvailable ? "已发现" : "未发现",
            sensorAvailable ? Color.rgb(96, 211, 148) : Color.rgb(255, 112, 128)
        );
        if (!sensorAvailable) {
            blockers++;
        }

        boolean heartPermission =
            checkSelfPermission(Manifest.permission.BODY_SENSORS)
                == PackageManager.PERMISSION_GRANTED;
        setDiagnostic(
            permissionDiagnostic,
            heartPermission ? "已授权" : "未授权",
            heartPermission ? Color.rgb(96, 211, 148) : Color.rgb(255, 112, 128)
        );
        if (!heartPermission) {
            blockers++;
        }

        int gattColor;
        String gattValue;
        if (state.gattReady) {
            gattValue = "已创建";
            gattColor = Color.rgb(96, 211, 148);
        } else if (state.running && !state.error.isEmpty()) {
            gattValue = "创建失败";
            gattColor = Color.rgb(255, 112, 128);
            blockers++;
        } else if (state.running) {
            gattValue = "正在创建";
            gattColor = Color.rgb(240, 184, 92);
            pending++;
        } else {
            gattValue = "开始后检测";
            gattColor = Color.rgb(240, 184, 92);
            pending++;
        }
        setDiagnostic(gattDiagnostic, gattValue, gattColor);

        boolean advertisingCapability = hasBleAdvertisingCapability();
        int broadcastColor;
        String broadcastValue;
        if (state.advertising) {
            broadcastValue = "广播成功";
            broadcastColor = Color.rgb(96, 211, 148);
        } else if (state.running && !state.error.isEmpty()) {
            broadcastValue = "启动失败";
            broadcastColor = Color.rgb(255, 112, 128);
            blockers++;
        } else if (!advertisingCapability) {
            broadcastValue = "当前不支持";
            broadcastColor = Color.rgb(255, 112, 128);
            blockers++;
        } else {
            broadcastValue = "可以尝试";
            broadcastColor = Color.rgb(240, 184, 92);
            pending++;
        }
        setDiagnostic(broadcastDiagnostic, broadcastValue, broadcastColor);

        boolean backgroundProtected = isBatteryOptimizationIgnored();
        setDiagnostic(
            backgroundDiagnostic,
            backgroundProtected ? "已设置" : "未设置",
            backgroundProtected
                ? Color.rgb(96, 211, 148)
                : Color.rgb(240, 184, 92)
        );
        if (!backgroundProtected) {
            pending++;
        }

        if (blockers > 0) {
            diagnosticSummary.setText(
                getString(R.string.diagnostic_blockers, blockers)
            );
            diagnosticSummary.setTextColor(Color.rgb(255, 142, 154));
        } else if (pending > 0) {
            diagnosticSummary.setText(
                getString(R.string.diagnostic_pending, pending)
            );
            diagnosticSummary.setTextColor(Color.rgb(240, 184, 92));
        } else {
            diagnosticSummary.setText("当前条件满足");
            diagnosticSummary.setTextColor(Color.rgb(96, 211, 148));
        }
    }

    private void setDiagnostic(DiagnosticRow row, String value, int color) {
        if (row == null) {
            return;
        }
        row.value.setText(value);
        row.value.setTextColor(color);
        row.dot.setBackground(rounded(color, 99, Color.TRANSPARENT));
        row.container.setContentDescription(row.title + "：" + value);
    }

    private boolean hasHeartRateSensor() {
        SensorManager manager = (SensorManager) getSystemService(SENSOR_SERVICE);
        if (manager == null) {
            return false;
        }
        try {
            return manager.getDefaultSensor(Sensor.TYPE_HEART_RATE, true) != null
                || manager.getDefaultSensor(Sensor.TYPE_HEART_RATE) != null;
        } catch (RuntimeException exception) {
            return false;
        }
    }

    private boolean hasBleAdvertisingCapability() {
        BluetoothManager manager =
            (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            return false;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            && checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE)
                != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        try {
            return adapter.getBluetoothLeAdvertiser() != null;
        } catch (SecurityException exception) {
            return false;
        } catch (RuntimeException exception) {
            return false;
        }
    }

    private boolean isBatteryOptimizationIgnored() {
        PowerManager powerManager = (PowerManager) getSystemService(POWER_SERVICE);
        return powerManager != null
            && powerManager.isIgnoringBatteryOptimizations(getPackageName());
    }

    @SuppressLint("BatteryLife")
    private void openBatteryProtection() {
        Uri packageUri = Uri.parse("package:" + getPackageName());
        Intent intent;
        if (isBatteryOptimizationIgnored()) {
            intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri);
        } else {
            intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri);
        }
        try {
            startActivity(intent);
        } catch (RuntimeException exception) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri));
        }
    }

    private boolean isBluetoothEnabled() {
        BluetoothManager manager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        BluetoothAdapter adapter = manager == null ? null : manager.getAdapter();
        return adapter != null && adapter.isEnabled();
    }

    private GradientDrawable rounded(int fillColor, int radiusDp, int strokeColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fillColor);
        drawable.setCornerRadius(dp(radiusDp));
        if (strokeColor != Color.TRANSPARENT) {
            drawable.setStroke(dp(1), strokeColor);
        }
        return drawable;
    }

    private RippleDrawable pressableSurface(int fillColor, int radiusDp, int strokeColor) {
        return new RippleDrawable(
            ColorStateList.valueOf(Color.argb(46, 255, 255, 255)),
            rounded(fillColor, radiusDp, strokeColor),
            null
        );
    }

    private int readBatteryLevelForUi() {
        long now = SystemClock.elapsedRealtime();
        if (lastBatteryLevel >= 0 && now - lastBatteryCheckAt < 15_000L) {
            return lastBatteryLevel;
        }
        lastBatteryCheckAt = now;
        try {
            BatteryManager manager = (BatteryManager) getSystemService(BATTERY_SERVICE);
            if (manager != null) {
                int level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
                if (level >= 0 && level <= 100) {
                    lastBatteryLevel = level;
                }
            }
        } catch (RuntimeException ignored) {
        }
        return lastBatteryLevel;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static final class BatteryGlyphView extends View {
        private final Paint outlinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bodyBounds = new RectF();
        private final RectF fillBounds = new RectF();
        private int level = -1;

        BatteryGlyphView(Context context) {
            super(context);
            float density = getResources().getDisplayMetrics().density;
            outlinePaint.setStyle(Paint.Style.STROKE);
            outlinePaint.setStrokeWidth(1.1f * density);
            outlinePaint.setStrokeCap(Paint.Cap.ROUND);
            outlinePaint.setColor(Color.rgb(135, 127, 136));
            fillPaint.setStyle(Paint.Style.FILL);
        }

        void setLevel(int nextLevel) {
            level = Math.max(0, Math.min(100, nextLevel));
            fillPaint.setColor(
                level <= 15
                    ? Color.rgb(255, 116, 137)
                    : Color.rgb(229, 220, 225)
            );
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float density = getResources().getDisplayMetrics().density;
            bodyBounds.set(
                1.25f * density,
                1.5f * density,
                17.6f * density,
                10.5f * density
            );
            float radius = 1.8f * density;
            canvas.drawRoundRect(bodyBounds, radius, radius, outlinePaint);

            float capTop = 4.1f * density;
            float capBottom = 7.9f * density;
            canvas.drawLine(
                18.2f * density,
                capTop,
                19.8f * density,
                capTop,
                outlinePaint
            );
            canvas.drawLine(
                19.8f * density,
                capTop,
                19.8f * density,
                capBottom,
                outlinePaint
            );
            canvas.drawLine(
                19.8f * density,
                capBottom,
                18.2f * density,
                capBottom,
                outlinePaint
            );

            if (level > 0) {
                float inset = 2.6f * density;
                float available = 12.9f * density;
                fillBounds.set(
                    inset,
                    2.85f * density,
                    inset + available * level / 100f,
                    9.15f * density
                );
                canvas.drawRoundRect(
                    fillBounds,
                    0.8f * density,
                    0.8f * density,
                    fillPaint
                );
            }
        }
    }

    private static final class DiagnosticRow {
        final String title;
        final View container;
        final View dot;
        final TextView value;

        DiagnosticRow(String title, View container, View dot, TextView value) {
            this.title = title;
            this.container = container;
            this.dot = dot;
            this.value = value;
        }
    }
}
