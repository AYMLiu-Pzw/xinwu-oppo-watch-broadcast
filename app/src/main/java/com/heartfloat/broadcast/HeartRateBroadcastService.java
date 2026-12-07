package com.heartfloat.broadcast;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattDescriptor;
import android.bluetooth.BluetoothGattServer;
import android.bluetooth.BluetoothGattServerCallback;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.AdvertiseCallback;
import android.bluetooth.le.AdvertiseData;
import android.bluetooth.le.AdvertiseSettings;
import android.bluetooth.le.BluetoothLeAdvertiser;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Build;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelUuid;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class HeartRateBroadcastService extends Service implements SensorEventListener {
    public static final String ACTION_START = "com.heartfloat.broadcast.action.START";
    public static final String ACTION_STOP = "com.heartfloat.broadcast.action.STOP";

    private static final String TAG = "HeartBroadcast";
    private static final String CHANNEL_ID = "heart_broadcast";
    private static final int NOTIFICATION_ID = 4217;
    private static final long NOTIFICATION_INTERVAL_MILLIS = 5_000L;
    private static final long FAST_ADVERTISING_WINDOW_MILLIS = 30_000L;
    private static final long ADVERTISING_RESTART_DELAY_MILLIS = 120L;
    private static final long HEART_RATE_WAKE_DELAY_MILLIS = 900L;
    private static final long HEART_RATE_WAKE_RETRY_DELAY_MILLIS = 1_800L;
    private static final String OPPO_HEART_RATE_PACKAGE = "com.heytap.wearable.heartrate";
    private static final String OPPO_HEART_RATE_ACTIVITY =
        "com.heytap.wearable.heart.view.HeartRateMainActivity";

    private static final UUID HEART_RATE_SERVICE_UUID =
        UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb");
    private static final UUID HEART_RATE_MEASUREMENT_UUID =
        UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb");
    private static final UUID BODY_SENSOR_LOCATION_UUID =
        UUID.fromString("00002a38-0000-1000-8000-00805f9b34fb");
    private static final UUID BATTERY_SERVICE_UUID =
        UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb");
    private static final UUID BATTERY_LEVEL_UUID =
        UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb");
    private static final UUID CLIENT_CHARACTERISTIC_CONFIG_UUID =
        UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    private SensorManager sensorManager;
    private Sensor heartRateSensor;
    private BluetoothManager bluetoothManager;
    private BluetoothAdapter bluetoothAdapter;
    private BluetoothLeAdvertiser advertiser;
    private BluetoothGattServer gattServer;
    private BluetoothGattCharacteristic measurementCharacteristic;
    private BluetoothGattCharacteristic bodySensorCharacteristic;
    private BluetoothGattCharacteristic batteryLevelCharacteristic;
    private BluetoothGattService pendingBatteryService;
    private PowerManager.WakeLock wakeLock;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private boolean heartRateWakeScheduled;
    private int heartRateWakeStep;

    private final Set<BluetoothDevice> connectedDevices =
        Collections.synchronizedSet(new HashSet<>());
    private final Set<BluetoothDevice> subscribedDevices =
        Collections.synchronizedSet(new HashSet<>());
    private final Set<BluetoothDevice> batterySubscribedDevices =
        Collections.synchronizedSet(new HashSet<>());

    private volatile boolean running;
    private volatile boolean advertising;
    private volatile boolean gattReady;
    private volatile int bpm = -1;
    private volatile int batteryLevel = -1;
    private volatile String sensorStatus = "心率传感器：等待启动";
    private volatile String broadcastStatus = "BLE 广播：关闭";
    private volatile String error = "";
    private volatile boolean includeDeviceNameInScanResponse = true;
    private volatile boolean resumeBroadcastOnBluetoothEnabled;
    private boolean useFastAdvertising = true;

    private long lastNotificationTime;
    private int lastNotificationBpm = Integer.MIN_VALUE;
    private int lastNotificationSubscribers = -1;
    private boolean lastNotificationAdvertising;
    private String lastNotificationError = "";

    private final BroadcastReceiver bluetoothStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!BluetoothAdapter.ACTION_STATE_CHANGED.equals(intent.getAction())) {
                return;
            }
            int state = intent.getIntExtra(
                BluetoothAdapter.EXTRA_STATE,
                BluetoothAdapter.ERROR
            );
            if (state == BluetoothAdapter.STATE_OFF && (running || advertising)) {
                resumeBroadcastOnBluetoothEnabled = true;
                stopBroadcast("蓝牙已关闭，等待自动恢复");
                error = "蓝牙已关闭，重新开启后会自动恢复广播";
                publish("等待蓝牙重新开启");
            } else if (state == BluetoothAdapter.STATE_ON
                && resumeBroadcastOnBluetoothEnabled) {
                resumeBroadcastOnBluetoothEnabled = false;
                startForegroundCompat();
                beginBroadcast();
            }
        }
    };

    private final BroadcastReceiver batteryStateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
                return;
            }
            int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            if (level >= 0 && scale > 0) {
                updateBatteryLevel(Math.round(level * 100f / scale));
            }
        }
    };

    private final Runnable advertisingDowngradeRunnable = new Runnable() {
        @Override
        public void run() {
            if (!running || !advertising || !useFastAdvertising) {
                return;
            }
            useFastAdvertising = false;
            BluetoothLeAdvertiser currentAdvertiser = advertiser;
            advertiser = null;
            advertising = false;
            if (currentAdvertiser != null) {
                try {
                    currentAdvertiser.stopAdvertising(advertiseCallback);
                } catch (SecurityException ignored) {
                } catch (RuntimeException ignored) {
                }
            }
            mainHandler.postDelayed(
                HeartRateBroadcastService.this::startAdvertising,
                ADVERTISING_RESTART_DELAY_MILLIS
            );
        }
    };

    private final Runnable advertisingRestoreRunnable = new Runnable() {
        @Override
        public void run() {
            if (!running || !connectedDevices.isEmpty()) {
                return;
            }
            useFastAdvertising = true;
            BluetoothLeAdvertiser currentAdvertiser = advertiser;
            advertiser = null;
            advertising = false;
            if (currentAdvertiser != null) {
                try {
                    currentAdvertiser.stopAdvertising(advertiseCallback);
                } catch (SecurityException ignored) {
                } catch (RuntimeException ignored) {
                }
            }
            mainHandler.postDelayed(
                HeartRateBroadcastService.this::startAdvertising,
                ADVERTISING_RESTART_DELAY_MILLIS
            );
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        bluetoothManager = (BluetoothManager) getSystemService(BLUETOOTH_SERVICE);
        PowerManager powerManager = (PowerManager) getSystemService(POWER_SERVICE);
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "HeartBroadcast::BroadcastService"
        );
        wakeLock.setReferenceCounted(false);
        createNotificationChannel();
        IntentFilter bluetoothFilter = new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(
                bluetoothStateReceiver,
                bluetoothFilter,
                Context.RECEIVER_EXPORTED
            );
            Intent batteryIntent = registerReceiver(
                batteryStateReceiver,
                new IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                Context.RECEIVER_NOT_EXPORTED
            );
            applyBatteryIntent(batteryIntent);
        } else {
            registerReceiver(bluetoothStateReceiver, bluetoothFilter);
            Intent batteryIntent = registerReceiver(
                batteryStateReceiver,
                new IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            );
            applyBatteryIntent(batteryIntent);
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            RunPreference.setDesiredRunning(this, false);
            HeartBroadcastWatchdogJob.cancel(this);
            resumeBroadcastOnBluetoothEnabled = false;
            stopBroadcast("广播已停止");
            stopForeground(true);
            stopSelf();
            return START_NOT_STICKY;
        }

        startForegroundCompat();
        beginBroadcast();
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        resumeBroadcastOnBluetoothEnabled = false;
        try {
            unregisterReceiver(bluetoothStateReceiver);
        } catch (RuntimeException ignored) {
        }
        try {
            unregisterReceiver(batteryStateReceiver);
        } catch (RuntimeException ignored) {
        }
        stopBroadcast("服务已关闭");
        super.onDestroy();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        RunPreference.waitForManualOpen(this);
        HeartBroadcastWatchdogJob.cancel(this);
        resumeBroadcastOnBluetoothEnabled = false;
        stopBroadcast("应用已关闭，下次打开时恢复");
        stopForeground(true);
        stopSelf();
        super.onTaskRemoved(rootIntent);
    }

    private void startForegroundCompat() {
        Notification notification = buildNotification();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            );
        } else {
            startForeground(NOTIFICATION_ID, notification);
        }
    }

    private void beginBroadcast() {
        if (running) {
            return;
        }

        running = true;
        gattReady = false;
        useFastAdvertising = true;
        error = "";
        publish("正在启动广播");

        if (bluetoothManager == null) {
            fail("系统没有提供 BluetoothManager");
            return;
        }

        bluetoothAdapter = bluetoothManager.getAdapter();
        if (bluetoothAdapter == null) {
            fail("设备没有蓝牙适配器");
            return;
        }
        if (!bluetoothAdapter.isEnabled()) {
            resumeBroadcastOnBluetoothEnabled = true;
            fail("蓝牙未开启，开启后会自动启动");
            return;
        }
        resumeBroadcastOnBluetoothEnabled = false;

        startHeartRateSensor();
        scheduleHeartRateWake();
        startGattServer();
    }

    private void startHeartRateSensor() {
        try {
            // Prefer the wake-up sensor so measurement can continue while the watch display sleeps.
            heartRateSensor = sensorManager == null
                ? null
                : sensorManager.getDefaultSensor(Sensor.TYPE_HEART_RATE, true);
            if (heartRateSensor == null && sensorManager != null) {
                heartRateSensor = sensorManager.getDefaultSensor(Sensor.TYPE_HEART_RATE);
            }
        } catch (SecurityException exception) {
            sensorStatus = "心率传感器：身体传感器权限不可用";
            error = exception.getMessage() == null ? "身体传感器权限不可用" : exception.getMessage();
            return;
        } catch (RuntimeException exception) {
            sensorStatus = "心率传感器：系统读取传感器失败";
            error = exception.getMessage() == null ? "系统读取传感器失败" : exception.getMessage();
            return;
        }

        if (heartRateSensor == null) {
            sensorStatus = "心率传感器：未发现 TYPE_HEART_RATE（广播仍会尝试启动）";
            publish("等待标准心率传感器");
            return;
        }

        boolean registered = registerHeartRateListener(SensorManager.SENSOR_DELAY_NORMAL);
        sensorStatus = registered
            ? "心率传感器：已注册，等待有效读数（" + heartRateSensor.getName() + "）"
            : "心率传感器：注册失败";
        publish("正在准备心率广播");
    }

    private boolean registerHeartRateListener(int samplingPeriodUs) {
        if (sensorManager == null || heartRateSensor == null) {
            return false;
        }
        try {
            sensorManager.unregisterListener(this);
        } catch (SecurityException ignored) {
        } catch (RuntimeException ignored) {
        }
        try {
            boolean registered = sensorManager.registerListener(
                this,
                heartRateSensor,
                samplingPeriodUs
            );
            if (registered) {
                error = "";
            }
            return registered;
        } catch (SecurityException exception) {
            error = "身体传感器权限已失效";
            return false;
        } catch (RuntimeException exception) {
            error = exception.getMessage() == null ? "心率传感器注册失败" : exception.getMessage();
            return false;
        }
    }

    private void scheduleHeartRateWake() {
        if (!running || bpm > 0 || heartRateWakeScheduled) {
            return;
        }
        heartRateWakeScheduled = true;
        heartRateWakeStep = 0;
        mainHandler.postDelayed(heartRateWakeRunnable, HEART_RATE_WAKE_DELAY_MILLIS);
    }

    private void cancelHeartRateWake() {
        mainHandler.removeCallbacks(heartRateWakeRunnable);
        heartRateWakeScheduled = false;
        heartRateWakeStep = 0;
    }

    private final Runnable heartRateWakeRunnable = new Runnable() {
        @Override
        public void run() {
            if (!running || bpm > 0) {
                cancelHeartRateWake();
                return;
            }

            if (heartRateWakeStep == 0) {
                boolean registered = registerHeartRateListener(SensorManager.SENSOR_DELAY_FASTEST);
                if (!registered) {
                    registered = registerHeartRateListener(SensorManager.SENSOR_DELAY_NORMAL);
                }
                sensorStatus = registered
                    ? "心率传感器：正在主动唤醒测量"
                    : "心率传感器：系统未能唤醒测量";
                publish(advertising ? "广播中（正在唤醒心率）" : "正在唤醒心率");
                heartRateWakeStep = 1;
                mainHandler.postDelayed(this, HEART_RATE_WAKE_RETRY_DELAY_MILLIS);
                return;
            }

            if (heartRateWakeStep == 1) {
                boolean measurementOpened = openVendorHeartRateMeasurement();
                sensorStatus = measurementOpened
                    ? "心率传感器：已唤起系统测量"
                    : "心率传感器：等待系统心率数据";
                publish(advertising ? "广播中（等待心率数据）" : "等待心率数据");
                heartRateWakeStep = 2;
                if (measurementOpened) {
                    mainHandler.postDelayed(this, 12_000L);
                    return;
                }
            }
            cancelHeartRateWake();
        }
    };

    private boolean openVendorHeartRateMeasurement() {
        Intent measurementIntent = new Intent()
            .setComponent(new ComponentName(OPPO_HEART_RATE_PACKAGE, OPPO_HEART_RATE_ACTIVITY))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(measurementIntent);
            return true;
        } catch (SecurityException exception) {
            Log.w(TAG, "系统阻止自动打开心率测量界面", exception);
        } catch (RuntimeException exception) {
            Log.d(TAG, "当前设备没有 OPPO 心率测量入口", exception);
        }
        return false;
    }

    private void startGattServer() {
        try {
            gattServer = bluetoothManager.openGattServer(this, gattCallback);
            if (gattServer == null) {
                fail("无法创建 BLE GATT Server");
                return;
            }

            BluetoothGattService service = new BluetoothGattService(
                HEART_RATE_SERVICE_UUID,
                BluetoothGattService.SERVICE_TYPE_PRIMARY
            );

            measurementCharacteristic = new BluetoothGattCharacteristic(
                HEART_RATE_MEASUREMENT_UUID,
                BluetoothGattCharacteristic.PROPERTY_READ
                    | BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PERMISSION_READ
            );
            measurementCharacteristic.setValue(encodeHeartRate(Math.max(0, bpm)));
            BluetoothGattDescriptor clientConfig = new BluetoothGattDescriptor(
                CLIENT_CHARACTERISTIC_CONFIG_UUID,
                BluetoothGattDescriptor.PERMISSION_READ
                    | BluetoothGattDescriptor.PERMISSION_WRITE
            );
            clientConfig.setValue(BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE);
            measurementCharacteristic.addDescriptor(clientConfig);
            service.addCharacteristic(measurementCharacteristic);

            bodySensorCharacteristic = new BluetoothGattCharacteristic(
                BODY_SENSOR_LOCATION_UUID,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ
            );
            bodySensorCharacteristic.setValue(new byte[] {2});
            service.addCharacteristic(bodySensorCharacteristic);

            BluetoothGattService batteryService = new BluetoothGattService(
                BATTERY_SERVICE_UUID,
                BluetoothGattService.SERVICE_TYPE_PRIMARY
            );
            batteryLevelCharacteristic = new BluetoothGattCharacteristic(
                BATTERY_LEVEL_UUID,
                BluetoothGattCharacteristic.PROPERTY_READ
                    | BluetoothGattCharacteristic.PROPERTY_NOTIFY,
                BluetoothGattCharacteristic.PERMISSION_READ
            );
            int initialBattery = readBatteryLevel();
            batteryLevel = initialBattery;
            batteryLevelCharacteristic.setValue(
                new byte[] {(byte) Math.max(0, initialBattery)}
            );
            BluetoothGattDescriptor batteryConfig = new BluetoothGattDescriptor(
                CLIENT_CHARACTERISTIC_CONFIG_UUID,
                BluetoothGattDescriptor.PERMISSION_READ
                    | BluetoothGattDescriptor.PERMISSION_WRITE
            );
            batteryConfig.setValue(BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE);
            batteryLevelCharacteristic.addDescriptor(batteryConfig);
            batteryService.addCharacteristic(batteryLevelCharacteristic);

            pendingBatteryService = batteryService;
            if (!gattServer.addService(service)) {
                fail("BLE 心率服务注册失败");
                return;
            }
            broadcastStatus = "BLE 广播：正在注册心率服务";
            publish("正在创建标准 BLE 心率设备");
        } catch (SecurityException exception) {
            fail("蓝牙权限被系统拒绝：" + exception.getMessage());
        } catch (RuntimeException exception) {
            fail("BLE 初始化失败：" + exception.getMessage());
        }
    }

    private final BluetoothGattServerCallback gattCallback = new BluetoothGattServerCallback() {
        @Override
        public void onServiceAdded(int status, BluetoothGattService service) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                fail("GATT 服务添加失败，状态码 " + status);
                return;
            }
            if (HEART_RATE_SERVICE_UUID.equals(service.getUuid())) {
                BluetoothGattServer server = gattServer;
                if (pendingBatteryService == null || server == null) {
                    fail("BLE 电量服务注册失败");
                    return;
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    && checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)
                        != PackageManager.PERMISSION_GRANTED) {
                    fail("蓝牙连接权限已失效，无法注册电量服务");
                    return;
                }
                try {
                    if (!server.addService(pendingBatteryService)) {
                        fail("BLE 电量服务注册失败");
                        return;
                    }
                } catch (SecurityException exception) {
                    fail("蓝牙连接权限已失效：" + exception.getMessage());
                    return;
                } catch (RuntimeException exception) {
                    fail("BLE 电量服务注册异常：" + exception.getMessage());
                    return;
                }
                broadcastStatus = "BLE 广播：心率服务已注册";
                publish("正在添加电量服务");
            } else if (BATTERY_SERVICE_UUID.equals(service.getUuid())) {
                pendingBatteryService = null;
                gattReady = true;
                broadcastStatus = "BLE 广播：服务已注册";
                publish("正在启动标准心率广播");
                startAdvertising();
            }
        }

        @Override
        public void onConnectionStateChange(
            BluetoothDevice device,
            int status,
            int newState
        ) {
            if (newState == BluetoothGatt.STATE_CONNECTED) {
                connectedDevices.add(device);
            } else if (newState == BluetoothGatt.STATE_DISCONNECTED) {
                connectedDevices.remove(device);
                subscribedDevices.remove(device);
                batterySubscribedDevices.remove(device);
                if (running && connectedDevices.isEmpty()) {
                    mainHandler.removeCallbacks(advertisingRestoreRunnable);
                    mainHandler.postDelayed(advertisingRestoreRunnable, 300L);
                }
            }
            publish(advertising ? "广播中" : "正在启动广播");
        }

        @Override
        public void onCharacteristicReadRequest(
            BluetoothDevice device,
            int requestId,
            int offset,
            BluetoothGattCharacteristic characteristic
        ) {
            if (HEART_RATE_MEASUREMENT_UUID.equals(characteristic.getUuid())) {
                respondWithValue(device, requestId, offset, encodeHeartRate(Math.max(0, bpm)));
            } else if (BODY_SENSOR_LOCATION_UUID.equals(characteristic.getUuid())) {
                respondWithValue(device, requestId, offset, new byte[] {2});
            } else if (BATTERY_LEVEL_UUID.equals(characteristic.getUuid())) {
                int level = readBatteryLevel();
                if (level >= 0) {
                    updateBatteryLevel(level);
                }
                respondWithValue(
                    device,
                    requestId,
                    offset,
                    new byte[] {(byte) Math.max(0, level)}
                );
            } else {
                sendResponseSafe(
                    device,
                    requestId,
                    offset,
                    BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED,
                    null
                );
            }
        }

        @Override
        public void onDescriptorWriteRequest(
            BluetoothDevice device,
            int requestId,
            BluetoothGattDescriptor descriptor,
            boolean preparedWrite,
            boolean responseNeeded,
            int offset,
            byte[] value
        ) {
            if (!CLIENT_CHARACTERISTIC_CONFIG_UUID.equals(descriptor.getUuid())
                || preparedWrite) {
                if (responseNeeded) {
                    sendResponseSafe(
                        device,
                        requestId,
                        offset,
                        BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED,
                        null
                    );
                }
                return;
            }
            if (value == null || value.length == 0) {
                if (responseNeeded) {
                    sendResponseSafe(
                        device,
                        requestId,
                        offset,
                        BluetoothGatt.GATT_INVALID_ATTRIBUTE_LENGTH,
                        null
                    );
                }
                return;
            }

            BluetoothGattCharacteristic configuredCharacteristic = descriptor.getCharacteristic();
            boolean heartRateConfig = configuredCharacteristic != null
                && HEART_RATE_MEASUREMENT_UUID.equals(configuredCharacteristic.getUuid());
            boolean batteryConfig = configuredCharacteristic != null
                && BATTERY_LEVEL_UUID.equals(configuredCharacteristic.getUuid());
            if (!heartRateConfig && !batteryConfig) {
                if (responseNeeded) {
                    sendResponseSafe(
                        device,
                        requestId,
                        offset,
                        BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED,
                        null
                    );
                }
                return;
            }

            boolean enabled = false;
            for (byte item : value) {
                enabled |= item != 0;
            }
            descriptor.setValue(
                enabled
                    ? BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    : BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
            );
            boolean newlySubscribed = false;
            boolean newlyBatterySubscribed = false;
            if (heartRateConfig) {
                if (enabled) {
                    newlySubscribed = subscribedDevices.add(device);
                } else {
                    subscribedDevices.remove(device);
                }
            } else if (batteryConfig) {
                if (enabled) {
                    newlyBatterySubscribed = batterySubscribedDevices.add(device);
                } else {
                    batterySubscribedDevices.remove(device);
                }
            }

            if (responseNeeded) {
                sendResponseSafe(
                    device,
                    requestId,
                    offset,
                    BluetoothGatt.GATT_SUCCESS,
                    null
                );
            }
            if (heartRateConfig) {
                publish(advertising ? "广播中" : "正在启动广播");
                if (newlySubscribed && bpm > 0) {
                    notifyDevice(device, bpm);
                } else if (newlySubscribed) {
                    scheduleHeartRateWake();
                }
            } else if (newlyBatterySubscribed) {
                int level = readBatteryLevel();
                if (level >= 0) {
                    updateBatteryLevel(level);
                }
                notifyBatteryDevice(device, batteryLevel);
            }
        }

        @Override
        public void onDescriptorReadRequest(
            BluetoothDevice device,
            int requestId,
            int offset,
            BluetoothGattDescriptor descriptor
        ) {
            if (!CLIENT_CHARACTERISTIC_CONFIG_UUID.equals(descriptor.getUuid())) {
                sendResponseSafe(
                    device,
                    requestId,
                    offset,
                    BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED,
                    null
                );
                return;
            }
            BluetoothGattCharacteristic configuredCharacteristic = descriptor.getCharacteristic();
            boolean enabled;
            if (configuredCharacteristic != null
                && BATTERY_LEVEL_UUID.equals(configuredCharacteristic.getUuid())) {
                enabled = batterySubscribedDevices.contains(device);
            } else if (configuredCharacteristic != null
                && HEART_RATE_MEASUREMENT_UUID.equals(configuredCharacteristic.getUuid())) {
                enabled = subscribedDevices.contains(device);
            } else {
                sendResponseSafe(
                    device,
                    requestId,
                    offset,
                    BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED,
                    null
                );
                return;
            }
            byte[] value = enabled
                ? BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                : BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE;
            respondWithValue(device, requestId, offset, value);
        }
    };

    private void respondWithValue(
        BluetoothDevice device,
        int requestId,
        int offset,
        byte[] value
    ) {
        if (offset < 0 || offset > value.length) {
            sendResponseSafe(
                device,
                requestId,
                offset,
                BluetoothGatt.GATT_INVALID_OFFSET,
                null
            );
            return;
        }
        byte[] body = offset == 0
            ? value
            : Arrays.copyOfRange(value, offset, value.length);
        sendResponseSafe(
            device,
            requestId,
            offset,
            BluetoothGatt.GATT_SUCCESS,
            body
        );
    }

    private void sendResponseSafe(
        BluetoothDevice device,
        int requestId,
        int offset,
        int status,
        byte[] value
    ) {
        BluetoothGattServer server = gattServer;
        if (server == null) {
            return;
        }
        try {
            server.sendResponse(device, requestId, status, offset, value);
        } catch (SecurityException exception) {
            fail("蓝牙 GATT 响应权限已失效：" + exception.getMessage());
        } catch (RuntimeException exception) {
            Log.w(TAG, "GATT 响应失败", exception);
        }
    }

    private synchronized void startAdvertising() {
        if (!running || gattServer == null || advertiser != null || advertising) {
            return;
        }
        try {
            advertiser = bluetoothAdapter.getBluetoothLeAdvertiser();
            if (advertiser == null) {
                fail("系统不支持 BLE 外设广播");
                return;
            }

            AdvertiseSettings settings = new AdvertiseSettings.Builder()
                .setAdvertiseMode(
                    useFastAdvertising
                        ? AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY
                        : AdvertiseSettings.ADVERTISE_MODE_BALANCED
                )
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                .setConnectable(true)
                .setTimeout(0)
                .build();

            AdvertiseData primaryData = new AdvertiseData.Builder()
                .addServiceUuid(new ParcelUuid(HEART_RATE_SERVICE_UUID))
                .addServiceUuid(new ParcelUuid(BATTERY_SERVICE_UUID))
                .setIncludeDeviceName(false)
                .build();
            AdvertiseData scanResponse = includeDeviceNameInScanResponse
                ? new AdvertiseData.Builder().setIncludeDeviceName(true).build()
                : null;

            if (scanResponse == null) {
                advertiser.startAdvertising(settings, primaryData, advertiseCallback);
            } else {
                advertiser.startAdvertising(
                    settings,
                    primaryData,
                    scanResponse,
                    advertiseCallback
                );
            }
            broadcastStatus = "BLE 广播：正在启动";
            publish("正在启动标准心率广播");
        } catch (SecurityException exception) {
            fail("蓝牙广播权限被系统拒绝：" + exception.getMessage());
        } catch (RuntimeException exception) {
            fail("BLE 广播启动失败：" + exception.getMessage());
        }
    }

    private final AdvertiseCallback advertiseCallback = new AdvertiseCallback() {
        @Override
        public void onStartSuccess(AdvertiseSettings settingsInEffect) {
            advertising = true;
            broadcastStatus = "BLE 广播：已开启（心率与电量）";
            RunPreference.setDesiredRunning(
                HeartRateBroadcastService.this,
                true
            );
            HeartBroadcastWatchdogJob.schedule(HeartRateBroadcastService.this);
            acquireWakeLock();
            publish("广播中");
            if (useFastAdvertising) {
                mainHandler.removeCallbacks(advertisingDowngradeRunnable);
                mainHandler.postDelayed(
                    advertisingDowngradeRunnable,
                    FAST_ADVERTISING_WINDOW_MILLIS
                );
            }
        }

        @Override
        public void onStartFailure(int errorCode) {
            advertiser = null;
            if (errorCode == AdvertiseCallback.ADVERTISE_FAILED_DATA_TOO_LARGE
                && includeDeviceNameInScanResponse) {
                includeDeviceNameInScanResponse = false;
                Log.w(TAG, "扫描响应过大，去掉设备名后重试");
                startAdvertising();
                return;
            }
            fail(
                "BLE 广播启动失败：" + advertiseErrorName(errorCode)
                    + "（" + errorCode + "）"
            );
        }
    };

    private String advertiseErrorName(int errorCode) {
        switch (errorCode) {
            case AdvertiseCallback.ADVERTISE_FAILED_DATA_TOO_LARGE:
                return "广播数据过长";
            case AdvertiseCallback.ADVERTISE_FAILED_TOO_MANY_ADVERTISERS:
                return "同时广播的应用过多";
            case AdvertiseCallback.ADVERTISE_FAILED_ALREADY_STARTED:
                return "已有广播正在运行，请先停止其他心率广播应用";
            case AdvertiseCallback.ADVERTISE_FAILED_INTERNAL_ERROR:
                return "蓝牙内部错误";
            case AdvertiseCallback.ADVERTISE_FAILED_FEATURE_UNSUPPORTED:
                return "设备不支持 BLE 外设广播";
            default:
                return "未知错误";
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.sensor.getType() != Sensor.TYPE_HEART_RATE || event.values.length == 0) {
            return;
        }

        int nextBpm = Math.round(event.values[0]);
        if (event.accuracy == SensorManager.SENSOR_STATUS_NO_CONTACT) {
            sensorStatus = "心率传感器：未检测到皮肤接触";
            publish(advertising ? "广播中（等待贴腕）" : "等待皮肤接触");
            return;
        }
        if (nextBpm <= 0 || nextBpm > 260) {
            return;
        }

        bpm = nextBpm;
        cancelHeartRateWake();
        error = "";
        sensorStatus = "心率传感器：正在出数";
        acquireWakeLock();
        notifySubscribers(nextBpm);
        publish(advertising ? "广播中" : "正在启动广播");
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
        if (sensor.getType() == Sensor.TYPE_HEART_RATE
            && accuracy == SensorManager.SENSOR_STATUS_NO_CONTACT) {
            sensorStatus = "心率传感器：未检测到皮肤接触";
            publish(advertising ? "广播中（等待贴腕）" : "等待皮肤接触");
        }
    }

    private void notifySubscribers(int heartRate) {
        byte[] payload = encodeHeartRate(heartRate);
        if (measurementCharacteristic != null) {
            measurementCharacteristic.setValue(payload);
        }
        synchronized (subscribedDevices) {
            for (BluetoothDevice device : new HashSet<>(subscribedDevices)) {
                notifyDevice(device, heartRate);
            }
        }
    }

    private void notifyDevice(BluetoothDevice device, int heartRate) {
        BluetoothGattServer server = gattServer;
        BluetoothGattCharacteristic characteristic = measurementCharacteristic;
        if (server == null || characteristic == null) {
            return;
        }

        byte[] payload = encodeHeartRate(heartRate);
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                server.notifyCharacteristicChanged(device, characteristic, false, payload);
            } else {
                characteristic.setValue(payload);
                server.notifyCharacteristicChanged(device, characteristic, false);
            }
        } catch (SecurityException exception) {
            fail("发送心率通知的权限已失效：" + exception.getMessage());
        } catch (RuntimeException exception) {
            Log.w(TAG, "发送心率通知失败", exception);
        }
    }

    private void notifyBatterySubscribers(int level) {
        BluetoothGattCharacteristic characteristic = batteryLevelCharacteristic;
        if (characteristic == null || level < 0) {
            return;
        }
        byte[] payload = new byte[] {(byte) Math.max(0, Math.min(100, level))};
        characteristic.setValue(payload);
        synchronized (batterySubscribedDevices) {
            for (BluetoothDevice device : new HashSet<>(batterySubscribedDevices)) {
                notifyBatteryDevice(device, level);
            }
        }
    }

    private void notifyBatteryDevice(BluetoothDevice device, int level) {
        BluetoothGattServer server = gattServer;
        BluetoothGattCharacteristic characteristic = batteryLevelCharacteristic;
        if (server == null || characteristic == null || level < 0) {
            return;
        }
        byte[] payload = new byte[] {(byte) Math.max(0, Math.min(100, level))};
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                server.notifyCharacteristicChanged(device, characteristic, false, payload);
            } else {
                characteristic.setValue(payload);
                server.notifyCharacteristicChanged(device, characteristic, false);
            }
        } catch (SecurityException exception) {
            Log.w(TAG, "发送电量通知的权限已失效", exception);
        } catch (RuntimeException exception) {
            Log.w(TAG, "发送电量通知失败", exception);
        }
    }

    private void updateBatteryLevel(int level) {
        int clamped = Math.max(0, Math.min(100, level));
        if (batteryLevel == clamped) {
            return;
        }
        batteryLevel = clamped;
        BluetoothGattCharacteristic characteristic = batteryLevelCharacteristic;
        if (characteristic != null) {
            characteristic.setValue(new byte[] {(byte) clamped});
        }
        notifyBatterySubscribers(clamped);
    }

    private void applyBatteryIntent(Intent intent) {
        if (intent == null) {
            return;
        }
        int level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        if (level >= 0 && scale > 0) {
            updateBatteryLevel(Math.round(level * 100f / scale));
        }
    }

    private int readBatteryLevel() {
        try {
            BatteryManager manager = (BatteryManager) getSystemService(BATTERY_SERVICE);
            if (manager != null) {
                int level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
                if (level >= 0 && level <= 100) {
                    return level;
                }
            }
        } catch (RuntimeException exception) {
            Log.w(TAG, "读取系统电量失败", exception);
        }
        return batteryLevel;
    }

    @SuppressLint("WakelockTimeout")
    private void acquireWakeLock() {
        if (wakeLock == null || wakeLock.isHeld()) {
            return;
        }
        try {
            wakeLock.acquire();
        } catch (RuntimeException exception) {
            Log.w(TAG, "无法获取后台唤醒锁", exception);
        }
    }

    private static byte[] encodeHeartRate(int heartRate) {
        if (heartRate <= 255) {
            return new byte[] {
                0,
                (byte) Math.max(0, heartRate)
            };
        }
        return new byte[] {
            1,
            (byte) (heartRate & 0xff),
            (byte) ((heartRate >> 8) & 0xff)
        };
    }

    private void publish(String headline) {
        BroadcastState.update(
            running,
            advertising,
            gattReady,
            headline,
            sensorStatus,
            broadcastStatus,
            bpm,
            subscribedDevices.size(),
            error
        );
        updateNotification();
    }

    private void fail(String message) {
        Log.e(TAG, message);
        running = false;
        advertising = false;
        gattReady = false;
        releaseResources();
        error = message;
        broadcastStatus = message.startsWith("BLE")
            ? message
            : "BLE 广播：" + message;
        publish("启动失败");
    }

    private void stopBroadcast(String reason) {
        running = false;
        advertising = false;
        gattReady = false;
        releaseResources();

        bpm = -1;
        sensorStatus = "心率传感器：已停止";
        broadcastStatus = "BLE 广播：关闭";
        error = "";
        publish(reason);
    }

    private void releaseResources() {
        cancelHeartRateWake();
        mainHandler.removeCallbacks(advertisingDowngradeRunnable);
        mainHandler.removeCallbacks(advertisingRestoreRunnable);
        useFastAdvertising = true;
        if (sensorManager != null && heartRateSensor != null) {
            try {
                sensorManager.unregisterListener(this);
            } catch (SecurityException ignored) {
            } catch (RuntimeException ignored) {
            }
        }
        heartRateSensor = null;

        if (advertiser != null) {
            try {
                advertiser.stopAdvertising(advertiseCallback);
            } catch (SecurityException ignored) {
            } catch (RuntimeException ignored) {
            }
            advertiser = null;
        }

        if (gattServer != null) {
            try {
                gattServer.clearServices();
            } catch (SecurityException ignored) {
            } catch (RuntimeException ignored) {
            }
            try {
                gattServer.close();
            } catch (SecurityException ignored) {
            } catch (RuntimeException ignored) {
            }
            gattServer = null;
        }

        connectedDevices.clear();
        subscribedDevices.clear();
        batterySubscribedDevices.clear();
        measurementCharacteristic = null;
        bodySensorCharacteristic = null;
        batteryLevelCharacteristic = null;
        pendingBatteryService = null;
        includeDeviceNameInScanResponse = true;

        if (wakeLock != null && wakeLock.isHeld()) {
            try {
                wakeLock.release();
            } catch (RuntimeException ignored) {
            }
        }
    }

    private void createNotificationChannel() {
        NotificationChannel channel = new NotificationChannel(
            CHANNEL_ID,
            "心率广播",
            NotificationManager.IMPORTANCE_LOW
        );
        channel.setDescription("保持标准 BLE 心率广播运行");
        NotificationManager manager = getSystemService(NotificationManager.class);
        manager.createNotificationChannel(channel);
    }

    private Notification buildNotification() {
        Intent openIntent = new Intent(this, MainActivity.class);
        PendingIntent openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        Intent stopIntent = new Intent(this, HeartRateBroadcastService.class)
            .setAction(ACTION_STOP);
        PendingIntent stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );

        String title = bpm > 0 ? bpm + " BPM" : "心率广播";
        String content;
        if (!error.isEmpty()) {
            content = error;
        } else if (advertising) {
            int subscribers = subscribedDevices.size();
            content = subscribers > 0
                ? subscribers + " 台设备已订阅"
                : "广播中，等待设备连接";
        } else {
            content = "正在启动广播";
        }

        Notification.Builder builder = new Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_heart)
            .setContentTitle(title)
            .setContentText(content)
            .setSubText("0x180D 标准心率服务")
            .setContentIntent(openPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(
                new Notification.Action.Builder(
                    android.graphics.drawable.Icon.createWithResource(
                        this,
                        R.drawable.ic_heart
                    ),
                    "停止",
                    stopPendingIntent
                ).build()
            );
        return builder.build();
    }

    private void updateNotification() {
        long now = SystemClock.elapsedRealtime();
        int subscribers = subscribedDevices.size();
        boolean importantChanged =
            advertising != lastNotificationAdvertising
                || subscribers != lastNotificationSubscribers
                || !error.equals(lastNotificationError);
        boolean bpmChanged = bpm != lastNotificationBpm;
        if (!importantChanged && !bpmChanged) {
            return;
        }
        if (!importantChanged
            && now - lastNotificationTime < NOTIFICATION_INTERVAL_MILLIS) {
            return;
        }

        lastNotificationTime = now;
        lastNotificationBpm = bpm;
        lastNotificationSubscribers = subscribers;
        lastNotificationAdvertising = advertising;
        lastNotificationError = error;

        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager == null) {
            return;
        }
        try {
            manager.notify(NOTIFICATION_ID, buildNotification());
        } catch (SecurityException exception) {
            Log.w(TAG, "通知权限已关闭，广播继续运行", exception);
        }
    }
}
