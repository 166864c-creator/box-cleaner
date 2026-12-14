package com.chenyinhai.boxcleaner;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.usage.StorageStats;
import android.app.usage.StorageStatsManager;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.os.storage.StorageManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public class MainActivity extends Activity {
    private static final int BG = Color.parseColor("#0A1E3C");
    private static final int SKY = Color.parseColor("#38BDF8");
    private static final int CARD = Color.parseColor("#12325E");
    private TextView spaceView, junkView, statusView;
    private LinearLayout listBox;
    private Button cleanBtn;
    private final List<File> junk = new ArrayList<>();
    private final List<File> emptyDirs = new ArrayList<>();
    private final List<File> bigFiles = new ArrayList<>();
    private long junkBytes = 0;
    private volatile boolean scanning = false;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 36, 48, 48);
        scroll.addView(root);

        TextView title = text("盒子清理", 40, SKY, true);
        root.addView(title);
        spaceView = text("", 26, Color.WHITE, false);
        root.addView(spaceView);
        junkView = text("正在扫描垃圾…", 24, Color.parseColor("#BAE6FD"), false);
        root.addView(junkView);

        cleanBtn = bigButton("一键清理");
        cleanBtn.setOnClickListener(v -> confirmClean());
        root.addView(cleanBtn);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button rescan = bigButton("重新扫描");
        rescan.setOnClickListener(v -> scan());
        Button big = bigButton("大文件");
        big.setOnClickListener(v -> showBig());
        Button apps = bigButton("软件占用");
        apps.setOnClickListener(v -> showApps());
        row.addView(rescan, weight());
        row.addView(big, weight());
        row.addView(apps, weight());
        root.addView(row);

        statusView = text("", 20, Color.parseColor("#E0F2FE"), false);
        root.addView(statusView);
        listBox = new LinearLayout(this);
        listBox.setOrientation(LinearLayout.VERTICAL);
        root.addView(listBox);
        setContentView(scroll);

        updateSpace();
        if (Build.VERSION.SDK_INT >= 23 &&
                checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
        } else {
            scan();
        }
        cleanBtn.requestFocus();
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED) scan();
        else {
            junkView.setText("没有存储权限，扫不了垃圾。空间信息照常显示；请在系统设置里给「盒子清理」开存储权限后重新扫描。");
            statusView.setText("提示：拒绝权限不影响看空间，但一键清理用不了。");
        }
    }

    private LinearLayout.LayoutParams weight() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(6, 6, 6, 6);
        return lp;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        t.setPadding(8, 10, 8, 10);
        if (bold) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        return t;
    }

    private Button bigButton(String s) {
        Button btn = new Button(this);
        btn.setText(s); btn.setTextSize(26); btn.setTextColor(Color.WHITE);
        btn.setAllCaps(false); btn.setFocusable(true);
        btn.setPadding(24, 22, 24, 22);
        GradientDrawable normal = round(CARD, SKY, 2);
        GradientDrawable focused = round(Color.parseColor("#0369A1"), Color.WHITE, 5);
        android.graphics.drawable.StateListDrawable states =
                new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{}, normal);
        btn.setBackground(states);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(6, 10, 6, 10);
        btn.setLayoutParams(lp);
        return btn;
    }

    private GradientDrawable round(int fill, int stroke, int w) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill); g.setCornerRadius(18); g.setStroke(w, stroke);
        return g;
    }

    private void updateSpace() {
        try {
            StatFs fs = new StatFs(Environment.getExternalStorageDirectory().getPath());
            long total = fs.getTotalBytes(), free = fs.getAvailableBytes();
            spaceView.setText("总空间 " + fmt(total) + "　已用 " + fmt(total - free)
                    + "　剩余 " + fmt(free));
        } catch (Exception e) {
            spaceView.setText("空间信息读取失败：" + e.getMessage());
        }
    }

    private String fmt(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double v = bytes; String[] u = {"KB", "MB", "GB", "TB"}; int i = -1;
        while (v >= 1024 && i < 3) { v /= 1024; i++; }
        return String.format(Locale.CHINA, "%.1f %s", v, u[i]);
    }

    // ---------- 真扫描 ----------
    private void scan() {
        if (scanning) return;
        scanning = true;
        junkView.setText("正在扫描垃圾…");
        statusView.setText("");
        new Thread(() -> {
            List<File> j = new ArrayList<>(), e = new ArrayList<>(), big = new ArrayList<>();
            File sd = Environment.getExternalStorageDirectory();
            walk(sd, j, e, big, 0);
            Collections.sort(big, (a, c) -> Long.compare(c.length(), a.length()));
            if (big.size() > 20) big = new ArrayList<>(big.subList(0, 20));
            long sum = 0; for (File f : j) sum += f.length();
            final List<File> fj = j, fe = e, fb = big; final long fs = sum;
            runOnUiThread(() -> {
                junk.clear(); junk.addAll(fj);
                emptyDirs.clear(); emptyDirs.addAll(fe);
                bigFiles.clear(); bigFiles.addAll(fb);
                junkBytes = fs; scanning = false;
                junkView.setText("扫到垃圾 " + fj.size() + " 个文件、" + fe.size()
                        + " 个空文件夹，共 " + fmt(fs) + "（真扫出来的，不是估算）");
                updateSpace();
            });
        }).start();
    }

    private void walk(File dir, List<File> j, List<File> e, List<File> big, int depth) {
        if (depth > 8) return;
        File[] files;
        try { files = dir.listFiles(); } catch (Exception ex) { return; }
        if (files == null) return;
        if (files.length == 0 && depth > 0) { e.add(dir); return; }
        for (File f : files) {
            String name = f.getName().toLowerCase(Locale.ROOT);
            String path = f.getPath().toLowerCase(Locale.ROOT);
            if (f.isDirectory()) {
                // 不进应用的 files 目录（防误删数据），只进 cache
                if (path.contains("/android/data/") && name.equals("files")) continue;
                if (name.equals(".thumbnails")) { collectAll(f, j); continue; }
                walk(f, j, e, big, depth + 1);
            } else {
                boolean inCache = path.contains("/cache/") || path.contains("/.cache/");
                boolean junkExt = name.endsWith(".apk") || name.endsWith(".log")
                        || name.endsWith(".tmp") || name.endsWith(".temp")
                        || name.endsWith(".bak") || name.endsWith(".old");
                // 照片/视频/文档永不进垃圾清单（除非在 cache 目录里）
                if (inCache || junkExt) j.add(f);
                else if (f.length() >= 50L * 1024 * 1024) big.add(f);
            }
        }
    }

    private void collectAll(File dir, List<File> j) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isDirectory()) collectAll(f, j); else j.add(f);
        }
    }

    // ---------- 真清理 + 复扫验证 ----------
    private void confirmClean() {
        if (scanning) { toast("正在扫描，等一下"); return; }
        if (junk.isEmpty() && emptyDirs.isEmpty()) { toast("没扫到垃圾，先重新扫描"); return; }
        new AlertDialog.Builder(this)
                .setTitle("确认清理")
                .setMessage("将删除 " + junk.size() + " 个垃圾文件和 " + emptyDirs.size()
                        + " 个空文件夹，共 " + fmt(junkBytes)
                        + "。\n只删安装包残留、日志、临时文件和缓存，不动照片、视频、文档。")
                .setPositiveButton("清理", (d, w) -> doClean())
                .setNegativeButton("取消", null)
                .show();
    }

    private void doClean() {
        final List<File> targets = new ArrayList<>(junk);
        final List<File> dirs = new ArrayList<>(emptyDirs);
        final long before = junkBytes;
        statusView.setText("正在清理…");
        new Thread(() -> {
            long freed = 0; int failed = 0;
            for (File f : targets) {
                long len = f.length();
                if (f.delete()) freed += len; else failed++;
            }
            // 空目录从深到浅删
            Collections.sort(dirs, (a, c) -> c.getPath().length() - a.getPath().length());
            for (File d : dirs) { if (!d.delete()) failed++; }
            final long ff = freed; final int fail = failed;
            runOnUiThread(() -> {
                statusView.setText("清理完成：实际释放 " + fmt(ff) + "（扫到 " + fmt(before) + "）"
                        + (fail > 0 ? "，有 " + fail + " 项删不掉（多半是别的软件正占用或系统保护）" : "")
                        + "。正在复扫验证…");
                toast("已释放 " + fmt(ff));
                scan(); // 复扫验证
            });
        }).start();
    }

    // ---------- 大文件 ----------
    private void showBig() {
        listBox.removeAllViews();
        listBox.addView(text("大文件（50MB以上，前20个）——只列出来，删哪个你逐个确认", 24, SKY, true));
        if (bigFiles.isEmpty()) {
            listBox.addView(text("没扫到大文件，先重新扫描。", 22, Color.WHITE, false));
            return;
        }
        for (File f : bigFiles) {
            Button b = bigButton(fmt(f.length()) + "　" + f.getName() + "\n" + f.getPath());
            b.setTextSize(20); b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            b.setOnClickListener(v -> new AlertDialog.Builder(this)
                    .setTitle("删除这个文件？")
                    .setMessage(f.getPath() + "\n大小 " + fmt(f.length()) + "\n删了找不回来，确认吗？")
                    .setPositiveButton("删除", (d, w) -> {
                        long len = f.length();
                        if (f.delete()) { toast("已删除，释放 " + fmt(len)); scan(); showBig(); }
                        else toast("删不掉，可能正被占用或受保护");
                    })
                    .setNegativeButton("取消", null).show());
            listBox.addView(b);
        }
    }

    // ---------- 软件占用 ----------
    private void showApps() {
        listBox.removeAllViews();
        listBox.addView(text("软件占用（点软件跳系统设置，可清缓存/卸载）", 24, SKY, true));
        statusView.setText("正在读取软件列表…");
        new Thread(() -> {
            PackageManager pm = getPackageManager();
            List<ApplicationInfo> apps = pm.getInstalledApplications(0);
            List<Object[]> rows = new ArrayList<>();
            boolean hasUsage = false;
            StorageStatsManager ssm = null;
            if (Build.VERSION.SDK_INT >= 26) {
                ssm = (StorageStatsManager) getSystemService(STORAGE_STATS_SERVICE);
            }
            for (ApplicationInfo ai : apps) {
                if ((ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0
                        && pm.getLaunchIntentForPackage(ai.packageName) == null) continue;
                long size = -1;
                if (ssm != null) {
                    try {
                        StorageStats st = ssm.queryStatsForPackage(
                                StorageManager.UUID_DEFAULT, ai.packageName,
                                android.os.Process.myUserHandle());
                        size = st.getAppBytes() + st.getDataBytes() + st.getCacheBytes();
                        hasUsage = true;
                    } catch (Exception ignored) { }
                }
                rows.add(new Object[]{pm.getApplicationLabel(ai).toString(), ai.packageName, size});
            }
            Collections.sort(rows, (a, c) -> Long.compare((Long) c[2], (Long) a[2]));
            final boolean hu = hasUsage;
            runOnUiThread(() -> {
                statusView.setText(hu ? "大小是系统统计的真实占用（应用+数据+缓存）。"
                        : "现在拿不到每个软件的真实大小，需要开「使用情况访问权限」。点下面按钮去开，开完回来再点软件占用。");
                if (!hu) {
                    Button open = bigButton("去开使用情况访问权限");
                    open.setOnClickListener(v -> {
                        try { startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)); }
                        catch (Exception ex) { toast("打不开设置页，请到系统设置里手动开"); }
                    });
                    listBox.addView(open, 1);
                }
                for (Object[] r : rows) {
                    String sizeTxt = (Long) r[2] >= 0 ? fmt((Long) r[2]) : "大小未知";
                    Button b = bigButton(r[0] + "　" + sizeTxt + "\n" + r[1]);
                    b.setTextSize(20); b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                    final String pkg = (String) r[1];
                    b.setOnClickListener(v -> {
                        Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + pkg));
                        try { startActivity(i); } catch (Exception ex) { toast("打不开该软件设置页"); }
                    });
                    listBox.addView(b);
                }
            });
        }).start();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }
}
