package com.hudlab.diag;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.method.ScrollingMovementMethod;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

public class MainActivity extends Activity {

    private HudUdp udp;
    private NaviSniffer sniffer;
    private CarProbe carProbe;

    private EditText ipEt;
    private EditText portEt;
    private TextView logView;

    private final Handler handler = new Handler(Looper.getMainLooper());

    private int seq = 1;
    private int session = 1;
    private boolean keepalive = false;
    private boolean lampProbe = false;
    private int lampPhase = 0;
    private int tickCount = 0;

    private byte[] lastPng;
    private int lastW = 480, lastH = 240;
    private String lastName = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        XLog.init(this);
        XLog.setListener(new XLog.Listener() {
            @Override
            public void onLine(final String s) {
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        if (logView != null) {
                            logView.append(s + "\n");
                            if (logView.getText().length() > 60000) {
                                logView.setText(logView.getText().subSequence(30000, logView.getText().length()));
                            }
                        }
                    }
                });
            }
        });

        sniffer = new NaviSniffer(this);
        carProbe = new CarProbe(this);
        setContentView(buildUi());
        ensureUdp();

        XLog.line("日志文件: " + XLog.path());
        XLog.line("目标: " + udp.host() + ":" + udp.port());
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF101418);
        root.setPadding(12, 12, 12, 12);

        LinearLayout row0 = new LinearLayout(this);
        row0.setOrientation(LinearLayout.HORIZONTAL);
        ipEt = new EditText(this);
        ipEt.setText("192.168.10.1");
        ipEt.setTextSize(14);
        ipEt.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams lp0 = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 3f);
        row0.addView(ipEt, lp0);

        portEt = new EditText(this);
        portEt.setText("9508");
        portEt.setTextSize(14);
        portEt.setTextColor(Color.WHITE);
        LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        row0.addView(portEt, lp1);
        root.addView(row0);

        root.addView(row(new View[]{
                button("探活", new View.OnClickListener() {
                    public void onClick(View v) { doProbe(); }
                }),
                button("清屏", new View.OnClickListener() {
                    public void onClick(View v) { doClear(); }
                }),
                button("保活 开/关", new View.OnClickListener() {
                    public void onClick(View v) { toggleKeepalive(); }
                })
        }));

        root.addView(row(new View[]{
                button("推网格", new View.OnClickListener() {
                    public void onClick(View v) { push(Calib.grid(), "grid"); }
                }),
                button("推彩条", new View.OnClickListener() {
                    public void onClick(View v) { push(Calib.bars(), "bars"); }
                }),
                button("推定位块", new View.OnClickListener() {
                    public void onClick(View v) { push(Calib.locators(), "locate"); }
                })
        }));

        root.addView(row(new View[]{
                button("灯探针 开/关", new View.OnClickListener() {
                    public void onClick(View v) { toggleLamp(); }
                }),
                button("重推上一张", new View.OnClickListener() {
                    public void onClick(View v) { repush(); }
                })
        }));

        root.addView(row(new View[]{
                button("广播录制 开/关", new View.OnClickListener() {
                    public void onClick(View v) { toggleSniffer(); }
                }),
                button("请求车道", new View.OnClickListener() {
                    public void onClick(View v) { sniffer.request(10062); }
                }),
                button("请求地图态", new View.OnClickListener() {
                    public void onClick(View v) { sniffer.request(10061); }
                })
        }));

        root.addView(row(new View[]{
                button("车辆信号 开/关", new View.OnClickListener() {
                    public void onClick(View v) { toggleCar(); }
                }),
                button("root 诊断", new View.OnClickListener() {
                    public void onClick(View v) { rootDiag(); }
                }),
                button("清空日志", new View.OnClickListener() {
                    public void onClick(View v) { logView.setText(""); }
                })
        }));

        logView = new TextView(this);
        logView.setTextSize(9);
        logView.setTextColor(0xFFB9E7C8);
        logView.setTypeface(android.graphics.Typeface.MONOSPACE);
        logView.setMovementMethod(new ScrollingMovementMethod());

        ScrollView sc = new ScrollView(this);
        sc.addView(logView);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        root.addView(sc, lp);
        return root;
    }

    private LinearLayout row(View[] views) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setPadding(0, 6, 0, 0);
        for (View v : views) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            lp.rightMargin = 6;
            r.addView(v, lp);
        }
        return r;
    }

    private Button button(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(11);
        b.setAllCaps(false);
        b.setGravity(Gravity.CENTER);
        b.setOnClickListener(l);
        return b;
    }

    private void ensureUdp() {
        String host = ipEt == null ? "192.168.10.1" : ipEt.getText().toString().trim();
        int port = 9508;
        try {
            if (portEt != null) port = Integer.parseInt(portEt.getText().toString().trim());
        } catch (Throwable ignored) {}
        if (host.length() == 0) host = "192.168.10.1";
        if (udp == null || !udp.host().equals(host) || udp.port() != port) {
            if (udp != null) udp.close();
            udp = new HudUdp(host, port);
            XLog.line("目标地址 -> " + host + ":" + port);
        }
    }

    // ---------------- 动作 ----------------

    private void doProbe() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                ensureUdp();
                XLog.line("探活 " + udp.host() + ":" + udp.port() + " -> " + udp.probe());
            }
        }, "probe").start();
    }

    private void doClear() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                ensureUdp();
                udp.send(HudProto.hud1Clear(seq++));
                udp.send(HudProto.hudiClear(session++));
                lastPng = null;
                XLog.line("已发送清屏（HUD1 mode=0 + HUDI clear）");
            }
        }, "clear").start();
    }

    private void toggleKeepalive() {
        keepalive = !keepalive;
        XLog.line("保活(1s HUD1 空帧) = " + keepalive);
        if (keepalive) startTick();
    }

    private void toggleLamp() {
        lampProbe = !lampProbe;
        lampPhase = 0;
        XLog.line("灯探针 = " + lampProbe + "（每 5 秒换一相）");
        if (lampProbe) startTick();
    }

    private void toggleSniffer() {
        if (sniffer.isRunning()) sniffer.stop();
        else sniffer.start();
    }

    private void toggleCar() {
        if (carProbe.isRunning()) carProbe.stop();
        else carProbe.start();
    }

    private void repush() {
        if (lastPng == null) {
            XLog.line("还没有推过图");
            return;
        }
        final byte[] png = lastPng;
        final int w = lastW, h = lastH;
        final String name = lastName;
        new Thread(new Runnable() {
            @Override
            public void run() {
                sendPng(png, w, h, name + "(repush)");
            }
        }, "repush").start();
    }

    /** 渲染 Bitmap -> PNG -> HUDI 分片发送 */
    private void push(final Bitmap bmp, final String name) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    ensureUdp();
                    int w = bmp.getWidth(), h = bmp.getHeight();
                    int[] px = new int[w * h];
                    bmp.getPixels(px, 0, w, 0, 0, w, h);
                    long t0 = System.currentTimeMillis();
                    byte[] png = Png.encode(px, w, h);
                    long t1 = System.currentTimeMillis();
                    lastPng = png;
                    lastW = w;
                    lastH = h;
                    lastName = name;
                    XLog.line("渲染 " + name + " " + w + "x" + h + " PNG=" + png.length
                            + "B 编码=" + (t1 - t0) + "ms 分片=" + ((png.length + 1199) / 1200));
                    sendPng(png, w, h, name);
                } catch (Throwable t) {
                    XLog.line("推图失败: " + t);
                }
            }
        }, "push").start();
    }

    private void sendPng(byte[] png, int w, int h, String name) {
        ensureUdp();
        // 顺序：先空帧 HUD1，再 HUDI 分片
        udp.send(HudProto.hud1Empty(seq++));
        List<byte[]> chunks = HudProto.hudiChunks(png, session, 0, 0, w, h, 1200);
        long t0 = System.currentTimeMillis();
        int ok = udp.sendAll(chunks, 2);
        XLog.line("发送 " + name + " 分片 " + ok + "/" + chunks.size()
                + " 用时 " + (System.currentTimeMillis() - t0) + "ms session=" + session);
    }

    // ---------------- 1s tick ----------------

    private void startTick() {
        handler.removeCallbacks(tick);
        handler.post(tick);
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            tickCount++;
            if (keepalive) {
                final int s = seq++;
                new Thread(new Runnable() {
                    public void run() {
                        ensureUdp();
                        udp.send(HudProto.hud1Empty(s));
                    }
                }, "keepalive").start();
                if (lastPng != null && tickCount % 3 == 0) {
                    repush();
                }
            }
            if (lampProbe && tickCount % 5 == 0) {
                lampPhase = (lampPhase + 1) % 2;
                sendLampPhase(lampPhase);
            }
            if (keepalive || lampProbe) {
                handler.postDelayed(this, 1000);
            }
        }
    };

    /**
     * 相 0：4 盏灯 同方向、颜色 1/2/3/4 —— 用来看"哪些颜色字节出颜色"
     * 相 1：4 盏灯 同绿色、方向 1/2/3/4 —— 用来看方向字节映射
     * 两种文档的编码表不一致，靠这两相肉眼定死。
     */
    private void sendLampPhase(int phase) {
        final int[][] lamps = new int[4][3];
        if (phase == 0) {
            for (int i = 0; i < 4; i++) {
                lamps[i][0] = i + 1;   // color: 1,2,3,4
                lamps[i][1] = 0;       // dir: 0
                lamps[i][2] = 9;
            }
            XLog.line("灯探针相0：颜色 1/2/3/4（方向=0），倒计 9");
        } else {
            for (int i = 0; i < 4; i++) {
                lamps[i][0] = 4;       // color: 绿(4)
                lamps[i][1] = i + 1;   // dir: 1,2,3,4
                lamps[i][2] = 9;
            }
            XLog.line("灯探针相1：方向 1/2/3/4（颜色=4），倒计 9");
        }
        final int s = seq++;
        new Thread(new Runnable() {
            public void run() {
                ensureUdp();
                udp.send(HudProto.hud1(s, 1, lamps, null, 240, 40));
            }
        }, "lamp").start();
    }

    // ---------------- root 诊断 ----------------

    private void rootDiag() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                exec("id");
                exec("ip -o addr");
                exec("ip route");
                exec("grep -i 9508 /proc/net/nf_conntrack");
                exec("iptables -t nat -S OUTPUT");
                exec("ls -l /persistence/hud_overlay");
            }
        }, "root-diag").start();
    }

    private void exec(String cmd) {
        try {
            ProcessBuilder pb = new ProcessBuilder("sh", "-c", "su -c '" + cmd.replace("'", "'\\''") + "'");
            pb.redirectErrorStream(true);
            Process p = pb.start();
            java.io.BufferedReader r = new java.io.BufferedReader(
                    new java.io.InputStreamReader(p.getInputStream()));
            StringBuilder sb = new StringBuilder();
            String line;
            int n = 0;
            while ((line = r.readLine()) != null && n < 60) {
                sb.append(line).append("\n");
                n++;
            }
            p.waitFor();
            XLog.block("$ " + cmd, sb.length() == 0 ? "(空 / 无权限)" : sb.toString());
        } catch (Throwable t) {
            XLog.line("$ " + cmd + " 执行失败: " + t);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        handler.removeCallbacksAndMessages(null);
        if (sniffer != null) sniffer.stop();
        if (carProbe != null) carProbe.stop();
        if (udp != null) {
            udp.send(HudProto.hud1Clear(seq++));
            udp.close();
        }
    }
}
