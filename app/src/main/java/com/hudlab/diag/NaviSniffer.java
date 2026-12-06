package com.hudlab.diag;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;

import java.util.Set;

/** 抓高德车机版的动态广播，把 action / KEY_TYPE / 全部 extras 写日志 */
public class NaviSniffer {

    public static final String AMAP_PKG = "com.autonavi.amapauto";

    private final Context ctx;
    private boolean running;
    private int count;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!running || intent == null) return;
            count++;
            dump(intent);
        }
    };

    public NaviSniffer(Context ctx) {
        this.ctx = ctx;
    }

    public boolean isRunning() {
        return running;
    }

    public int count() {
        return count;
    }

    public void start() {
        if (running) return;
        IntentFilter f = new IntentFilter();
        f.addAction("AUTONAVI_STANDARD_BROADCAST_SEND");
        f.addAction("NAVITOOL_CRUISE_TRAFFIC_LIGHTS");
        f.addAction("AUTONAVI_STANDARD_BROADCAST_RECV");
        f.addAction("com.autonavi.amapauto.AUTONAVI_STANDARD_BROADCAST_SEND");
        try {
            ctx.registerReceiver(receiver, f);
            running = true;
            XLog.line("广播接收已启动（action×4）");
            request(10062);
            request(10061);
            request(12404);
        } catch (Throwable t) {
            XLog.line("注册广播失败: " + t);
        }
    }

    public void stop() {
        if (!running) return;
        try { ctx.unregisterReceiver(receiver); } catch (Throwable ignored) {}
        running = false;
        XLog.line("广播接收已停止，共收到 " + count + " 条");
    }

    /** 向高德请求：10062 车道 / 10061 最后一次地图状态 / 12404 地图状态 */
    public void request(int keyType) {
        try {
            Intent i = new Intent("AUTONAVI_STANDARD_BROADCAST_RECV");
            i.putExtra("KEY_TYPE", keyType);
            i.setPackage(AMAP_PKG);
            ctx.sendBroadcast(i);

            Intent j = new Intent("AUTONAVI_STANDARD_BROADCAST_RECV");
            j.putExtra("KEY_TYPE", keyType);
            ctx.sendBroadcast(j);
            XLog.line("已请求 KEY_TYPE=" + keyType);
        } catch (Throwable t) {
            XLog.line("请求 KEY_TYPE=" + keyType + " 失败: " + t);
        }
    }

    private void dump(Intent intent) {
        StringBuilder sb = new StringBuilder();
        sb.append("action=").append(intent.getAction());
        int keyType = intent.getIntExtra("KEY_TYPE", Integer.MIN_VALUE);
        String keyTypeHex = keyType == Integer.MIN_VALUE ? "?" : keyType + "/0x" + Integer.toHexString(keyType);
        sb.append(" KEY_TYPE=").append(keyTypeHex);

        Bundle b = intent.getExtras();
        if (b != null) {
            Set<String> keys = b.keySet();
            for (String k : keys) {
                if ("KEY_TYPE".equals(k)) continue;
                Object v = b.get(k);
                sb.append("\n    ").append(k).append(" = ");
                if (v instanceof byte[]) {
                    byte[] arr = (byte[]) v;
                    String s;
                    try { s = new String(arr, "UTF-8"); } catch (Throwable t) { s = ""; }
                    sb.append("byte[").append(arr.length).append("] ").append(preview(s));
                } else if (v instanceof Object[]) {
                    Object[] arr = (Object[]) v;
                    sb.append("array[").append(arr.length).append("]");
                    for (int i = 0; i < Math.min(arr.length, 8); i++) {
                        sb.append(" [").append(i).append("]=").append(String.valueOf(arr[i]));
                    }
                } else {
                    sb.append(String.valueOf(v));
                }
            }
        } else {
            sb.append(" (无 extras) uri=").append(intent.getDataString());
        }
        XLog.line(sb.toString());
    }

    private static String preview(String s) {
        if (s == null) return "null";
        String t = s.replace('\n', ' ').replace('\r', ' ');
        if (t.length() > 600) t = t.substring(0, 600) + "…(" + s.length() + ")";
        return t;
    }
}
