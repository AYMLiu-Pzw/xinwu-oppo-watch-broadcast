package com.heartfloat.broadcast;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public final class MainActivity extends Activity {
    private static final int PERMISSION_REQUEST = 42;

    private TextView statusTitle;
    private TextView bpmText;
    private TextView errorText;
    private Button actionButton;
    private Button keepAliveButton;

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
        ScrollView scrollView = new ScrollView(this);
        scrollView.setFillViewport(true);
        scrollView.setBackgroundColor(Color.rgb(13, 14, 17));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(16));
        scrollView.addView(
            root,
            new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT,
                ScrollView.LayoutParams.WRAP_CONTENT
            )
        );

        actionButton = minimalButton("开始广播", true, 48);
        actionButton.setOnClickListener(view -> onActionPressed());
        root.addView(
            actionButton,
            new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(48)
            )
        );

        LinearLayout bpmRow = new LinearLayout(this);
        bpmRow.setOrientation(LinearLayout.HORIZONTAL);
        bpmRow.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams bpmRowParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        bpmRowParams.topMargin = dp(26);
        root.addView(bpmRow, bpmRowParams);

        bpmText = new TextView(this);
        bpmText.setTextColor(Color.rgb(255, 110, 143));
        bpmText.setTextSize(64);
        bpmText.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        bpmText.setGravity(Gravity.CENTER);
        bpmText.setIncludeFontPadding(false);
        bpmRow.addView(bpmText);

        TextView bpmUnit = new TextView(this);
        bpmUnit.setText(R.string.bpm_unit);
        bpmUnit.setTextColor(Color.rgb(137, 130, 139));
        bpmUnit.setTextSize(11);
        bpmUnit.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        bpmUnit.setGravity(Gravity.BOTTOM);
        bpmUnit.setPadding(dp(7), 0, 0, dp(12));
        bpmRow.addView(bpmUnit);

        statusTitle = new TextView(this);
        statusTitle.setTextColor(Color.rgb(196, 189, 197));
        statusTitle.setTextSize(13);
        statusTitle.setGravity(Gravity.CENTER);
        statusTitle.setIncludeFontPadding(false);
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        statusParams.topMargin = dp(2);
        root.addView(statusTitle, statusParams);

        errorText = new TextView(this);
        errorText.setTextColor(Color.rgb(255, 142, 154));
        errorText.setTextSize(11);
        errorText.setGravity(Gravity.CENTER);
        errorText.setMaxLines(2);
        errorText.setVisibility(View.GONE);
        LinearLayout.LayoutParams errorParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        );
        errorParams.topMargin = dp(7);
        root.addView(errorText, errorParams);

        keepAliveButton = minimalButton("后台保护", false, 38);
        keepAliveButton.setTextSize(11);
        keepAliveButton.setOnClickListener(view -> openBatteryProtection());
        LinearLayout.LayoutParams keepAliveParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            dp(38)
        );
        keepAliveParams.topMargin = dp(18);
        root.addView(keepAliveButton, keepAliveParams);

        return scrollView;
    }

    private Button minimalButton(String text, boolean primary, int heightDp) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextSize(primary ? 14 : 11);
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
            rounded(
                primary ? Color.rgb(255, 110, 143) : Color.rgb(18, 17, 21),
                0,
                primary ? Color.TRANSPARENT : Color.rgb(55, 51, 58)
            )
        );
        button.setLayoutParams(
            new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(heightDp)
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
        String status;
        if (!bluetoothReady) {
            status = "请开启蓝牙";
        } else if (state.advertising) {
            if (state.subscribers > 0) {
                status = state.bpm > 0 ? "已连接" : "等待心率";
            } else {
                status = "等待电脑";
            }
        } else if (state.running) {
            status = "正在启动";
        } else {
            status = "未开启";
        }

        statusTitle.setText(status);
        bpmText.setText(state.bpm > 0 ? String.valueOf(state.bpm) : "--");
        actionButton.setText(state.running ? "停止广播" : "开始广播");
        actionButton.setTextColor(
            state.running ? Color.rgb(255, 110, 143) : Color.WHITE
        );
        actionButton.setBackground(
            rounded(
                state.running ? Color.rgb(18, 17, 21) : Color.rgb(255, 110, 143),
                0,
                state.running ? Color.rgb(255, 110, 143) : Color.TRANSPARENT
            )
        );

        boolean batteryProtected = isBatteryOptimizationIgnored();
        keepAliveButton.setVisibility(batteryProtected ? View.GONE : View.VISIBLE);

        String error = state.error;
        if (missingRequiredPermissions().length > 0) {
            error = "需要传感器与蓝牙权限";
        }
        errorText.setText(error);
        errorText.setVisibility(error.isEmpty() ? View.GONE : View.VISIBLE);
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

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
