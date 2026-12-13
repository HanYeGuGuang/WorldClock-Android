package com.hanyeguguang.worldclock;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * 世界时钟:通过各国家/地区的 NTP 时钟服务器校准时间,并每 10 分钟自动更新。
 * 联网失败时自动退回使用手机系统时间。
 */
public class MainActivity extends Activity {

    /** 各国家/地区 NTP 时钟服务器 {显示名, 主机名} */
    private static final String[][] SERVERS = {
            {"中国 · 阿里云", "ntp.aliyun.com"},
            {"中国 · 国家授时中心", "ntp.ntsc.ac.cn"},
            {"中国 · NTP 池", "cn.pool.ntp.org"},
            {"中国香港 · NTP 池", "hk.pool.ntp.org"},
            {"中国台湾 · NTP 池", "tw.pool.ntp.org"},
            {"日本 · NICT", "ntp.nict.jp"},
            {"韩国 · NTP 池", "kr.pool.ntp.org"},
            {"新加坡 · NTP 池", "sg.pool.ntp.org"},
            {"印度 · NTP 池", "in.pool.ntp.org"},
            {"俄罗斯 · NTP 池", "ru.pool.ntp.org"},
            {"德国 · PTB", "ptbtime1.ptb.de"},
            {"英国 · NTP 池", "uk.pool.ntp.org"},
            {"法国 · NTP 池", "fr.pool.ntp.org"},
            {"美国 · NIST", "time.nist.gov"},
            {"美国 · Google", "time.google.com"},
            {"美国 · Apple", "time.apple.com"},
            {"美国 · Cloudflare", "time.cloudflare.com"},
            {"加拿大 · NTP 池", "ca.pool.ntp.org"},
            {"澳大利亚 · NTP 池", "au.pool.ntp.org"},
            {"新西兰 · NTP 池", "nz.pool.ntp.org"},
            {"巴西 · NTP 池", "br.pool.ntp.org"},
            {"南非 · NTP 池", "za.pool.ntp.org"},
            {"全球 · NTP 池", "pool.ntp.org"},
    };

    private static final String[][] CITIES = {
            {"北京", "Asia/Shanghai"},
            {"东京", "Asia/Tokyo"},
            {"首尔", "Asia/Seoul"},
            {"新加坡", "Asia/Singapore"},
            {"迪拜", "Asia/Dubai"},
            {"莫斯科", "Europe/Moscow"},
            {"伦敦", "Europe/London"},
            {"巴黎", "Europe/Paris"},
            {"纽约", "America/New_York"},
            {"芝加哥", "America/Chicago"},
            {"洛杉矶", "America/Los_Angeles"},
            {"悉尼", "Australia/Sydney"},
            {"奥克兰", "Pacific/Auckland"},
    };

    private static final long AUTO_SYNC_INTERVAL_MS = 10 * 60 * 1000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Row> rows = new ArrayList<>();
    private TextView localTimeView;
    private TextView localDateView;
    private TextView statusView;

    /** 0 = 自动(逐个尝试),1.. = SERVERS[i-1] */
    private int selected = 0;
    private volatile boolean syncing = false;
    private boolean synced = false;
    private long offsetMs = 0;
    private String statusText = "";

    private SharedPreferences prefs;
    private String appVersion = "0";

    private static class Row {
        TimeZone tz;
        SimpleDateFormat timeFmt;
        SimpleDateFormat dateFmt;
        TextView time;
        TextView date;
    }

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            refresh();
            long now = System.currentTimeMillis();
            handler.postDelayed(this, 1000 - (now % 1000));
        }
    };

    private final Runnable autoSync = new Runnable() {
        @Override
        public void run() {
            sync();
            handler.postDelayed(this, AUTO_SYNC_INTERVAL_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("worldclock", MODE_PRIVATE);
        selected = Math.min(prefs.getInt("server", 0), SERVERS.length);
        appVersion = readVersion();
        buildUi();
        checkUpdate(true);   // 每次打开自动静默检查更新
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(ticker);
        handler.post(autoSync);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(ticker);
        handler.removeCallbacks(autoSync);
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#121418"));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(40), dp(20), dp(24));
        scroll.addView(root);

        root.addView(text("当前时间", 14, "#8A93A6", false));

        localTimeView = text("--:--:--", 52, "#FFFFFF", true);
        root.addView(localTimeView);

        localDateView = text("", 15, "#8A93A6", false);
        localDateView.setPadding(0, 0, 0, dp(16));
        root.addView(localDateView);

        root.addView(buildSyncPanel());

        for (String[] c : CITIES) {
            root.addView(buildRow(c[0], c[1]));
        }

        setContentView(scroll);
    }

    /** 时间源选择 + 同步状态 + 立即同步按钮 */
    private View buildSyncPanel() {
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.parseColor("#1C2028"));
        panel.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(16);
        panel.setLayoutParams(lp);

        panel.addView(text("时钟服务器 (NTP)", 14, "#8A93A6", false));

        List<String> names = new ArrayList<>();
        names.add("自动(逐个尝试)");
        for (String[] s : SERVERS) names.add(s[0] + "  " + s[1]);

        Spinner spinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(
                this, android.R.layout.simple_spinner_item, names);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(selected, false);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (pos == selected) return;
                selected = pos;
                prefs.edit().putInt("server", pos).apply();
                sync();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        panel.addView(spinner);

        statusView = text("等待同步…", 13, "#8A93A6", false);
        statusView.setPadding(0, dp(6), 0, dp(8));
        panel.addView(statusView);

        Button btn = new Button(this);
        btn.setText("立即同步");
        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sync();
            }
        });
        panel.addView(btn);

        Button upd = new Button(this);
        upd.setText("检查更新(当前 v" + appVersion + ")");
        upd.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                checkUpdate(false);
            }
        });
        panel.addView(upd);

        return panel;
    }

    // ---------------- 检查更新 ----------------

    private String readVersion() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return v == null ? "0" : v;
        } catch (Exception e) {
            return "0";
        }
    }

    /** silent=true:自动检查,只有发现(且未被"跳过")的新版本才弹窗;false:手动检查,任何结果都提示。 */
    private void checkUpdate(final boolean silent) {
        final String url = UpdateChecker.UPDATE_URL;
        if (!UpdateChecker.isConfigured(url)) {
            if (!silent) Toast.makeText(this, "尚未配置更新地址(见 set_update_url.py)", Toast.LENGTH_LONG).show();
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                UpdateChecker.Info info = null;
                boolean failed = false;
                try {
                    info = UpdateChecker.fetch(url);
                } catch (Exception e) {
                    failed = true;
                }
                final UpdateChecker.Info fi = info;
                final boolean ff = failed;
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        onUpdateResult(fi, ff, silent);
                    }
                });
            }
        }).start();
    }

    private void onUpdateResult(UpdateChecker.Info info, boolean failed, boolean silent) {
        if (isFinishing() || isDestroyed()) return;
        if (failed || info == null) {
            if (!silent) Toast.makeText(this, "检查更新失败(未联网或更新地址不可用)", Toast.LENGTH_LONG).show();
            return;
        }
        if (!UpdateChecker.isNewer(info.version, appVersion)) {
            if (!silent) Toast.makeText(this, "已是最新版本 v" + appVersion, Toast.LENGTH_SHORT).show();
            return;
        }
        if (silent && info.version.equals(prefs.getString("skip_version", ""))) return;
        showUpdateDialog(info);
    }

    private void showUpdateDialog(final UpdateChecker.Info info) {
        String msg = (info.notes.isEmpty() ? "" : info.notes + "\n\n")
                + "当前版本 v" + appVersion + ",最新版本 v" + UpdateChecker.display(info.version);
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle("发现新版本 v" + UpdateChecker.display(info.version))
                .setMessage(msg)
                .setNegativeButton("稍后", null)
                .setNeutralButton("跳过此版本", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        prefs.edit().putString("skip_version", info.version).apply();
                    }
                });
        if (UpdateChecker.isSafeLink(info.url)) {
            b.setPositiveButton("前往下载", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface d, int which) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(info.url)));
                    } catch (Exception e) {
                        Toast.makeText(MainActivity.this, "无法打开下载链接", Toast.LENGTH_LONG).show();
                    }
                }
            });
        }
        b.show();
    }

    private View buildRow(String city, String zoneId) {
        Row r = new Row();
        r.tz = TimeZone.getTimeZone(zoneId);
        r.timeFmt = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
        r.timeFmt.setTimeZone(r.tz);
        r.dateFmt = new SimpleDateFormat("M月d日 EEE", Locale.getDefault());
        r.dateFmt.setTimeZone(r.tz);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundColor(Color.parseColor("#1C2028"));
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(10);
        row.setLayoutParams(lp);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        left.addView(text(city, 18, "#FFFFFF", false));
        r.date = text("", 13, "#8A93A6", false);
        left.addView(r.date);
        row.addView(left);

        r.time = text("", 26, "#FFFFFF", true);
        row.addView(r.time);

        rows.add(r);
        return row;
    }

    private TextView text(String s, int sp, String color, boolean mono) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(Color.parseColor(color));
        if (mono) t.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        return t;
    }

    /** 后台线程查询 NTP,完成后回到主线程更新偏差与状态 */
    private void sync() {
        if (syncing) return;
        syncing = true;
        statusView.setText("正在同步…");
        final int sel = selected;

        new Thread(new Runnable() {
            @Override
            public void run() {
                NtpClient.Result res = null;
                if (sel == 0) {
                    for (String[] s : SERVERS) {
                        res = NtpClient.query(s[1], 2500);
                        if (res != null) {
                            res.server = s[0];
                            break;
                        }
                    }
                } else {
                    String[] s = SERVERS[sel - 1];
                    res = NtpClient.query(s[1], 4000);
                    if (res != null) res.server = s[0];
                }
                final NtpClient.Result result = res;
                handler.post(new Runnable() {
                    @Override
                    public void run() {
                        syncing = false;
                        onSyncDone(result);
                    }
                });
            }
        }).start();
    }

    private void onSyncDone(NtpClient.Result r) {
        if (r != null) {
            offsetMs = r.offsetMs;
            synced = true;
            String at = new SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                    .format(new Date());
            statusText = String.format(Locale.US,
                    "已同步:%s\n手机时间偏差 %+d ms · 延迟 %d ms · 更新于 %s(每 10 分钟自动更新)",
                    r.server, r.offsetMs, r.delayMs, at);
        } else if (synced) {
            statusText = "同步失败(网络或服务器不可用),沿用上次校准结果";
        } else {
            statusText = "同步失败(网络不通或 UDP 123 端口被拦截),当前使用手机系统时间";
        }
        statusView.setText(statusText);
    }

    private void refresh() {
        // 手机系统时间 + NTP 校准偏差
        Date now = new Date(System.currentTimeMillis() + offsetMs);
        SimpleDateFormat lt = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
        SimpleDateFormat ld = new SimpleDateFormat("yyyy年M月d日 EEEE", Locale.getDefault());
        localTimeView.setText(lt.format(now));
        localDateView.setText(ld.format(now) + "  " + TimeZone.getDefault().getID());

        for (Row r : rows) {
            r.time.setText(r.timeFmt.format(now));
            r.date.setText(r.dateFmt.format(now) + "  " + offset(r.tz, now));
        }
    }

    private static String offset(TimeZone tz, Date d) {
        int mins = tz.getOffset(d.getTime()) / 60000;
        char sign = mins >= 0 ? '+' : '-';
        mins = Math.abs(mins);
        return String.format(Locale.US, "UTC%c%02d:%02d", sign, mins / 60, mins % 60);
    }
}
