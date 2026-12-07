package com.heartfloat.broadcast;

public final class BroadcastState {
    public static final class Snapshot {
        public final boolean running;
        public final boolean advertising;
        public final boolean gattReady;
        public final String headline;
        public final String sensor;
        public final String broadcast;
        public final int bpm;
        public final int subscribers;
        public final String error;

        Snapshot(
            boolean running,
            boolean advertising,
            boolean gattReady,
            String headline,
            String sensor,
            String broadcast,
            int bpm,
            int subscribers,
            String error
        ) {
            this.running = running;
            this.advertising = advertising;
            this.gattReady = gattReady;
            this.headline = headline;
            this.sensor = sensor;
            this.broadcast = broadcast;
            this.bpm = bpm;
            this.subscribers = subscribers;
            this.error = error;
        }
    }

    private static volatile Snapshot current = new Snapshot(
        false,
        false,
        false,
        "尚未开始广播",
        "心率传感器：等待启动",
        "BLE 广播：关闭",
        -1,
        0,
        ""
    );

    private BroadcastState() {
    }

    public static Snapshot get() {
        return current;
    }

    static synchronized void update(
        boolean running,
        boolean advertising,
        boolean gattReady,
        String headline,
        String sensor,
        String broadcast,
        int bpm,
        int subscribers,
        String error
    ) {
        current = new Snapshot(
            running,
            advertising,
            gattReady,
            headline,
            sensor,
            broadcast,
            bpm,
            subscribers,
            error
        );
    }
}
