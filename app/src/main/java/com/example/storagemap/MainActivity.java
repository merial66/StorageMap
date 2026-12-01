package com.example.storagemap;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.text.format.Formatter;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

public class MainActivity extends Activity {

    private static final int REQ_PERM = 1;

    private TextView info, pathView, status;
    private ProgressBar bar;
    private Button upBtn, rescanBtn;
    private TreemapView map;

    private Node root, current;
    private volatile boolean scanning = false;
    private volatile long scanned = 0;
    private volatile String lastPath = "";
    private final Handler handler = new Handler(Looper.getMainLooper());

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(Color.WHITE);

        info = new TextView(this);
        info.setTextSize(14);
        info.setTextColor(Color.BLACK);
        info.setPadding(dp(12), dp(12), dp(12), dp(4));
        col.addView(info);

        bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(10));
        bp.setMargins(dp(12), 0, dp(12), dp(4));
        col.addView(bar, bp);

        status = new TextView(this);
        status.setTextSize(12);
        status.setTextColor(Color.DKGRAY);
        status.setPadding(dp(12), 0, dp(12), dp(4));
        col.addView(status);

        pathView = new TextView(this);
        pathView.setTextSize(13);
        pathView.setTextColor(Color.rgb(0, 80, 160));
        pathView.setPadding(dp(12), dp(4), dp(12), dp(4));
        col.addView(pathView);

        map = new TreemapView(this);
        col.addView(map, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.CENTER);
        upBtn = new Button(this);
        upBtn.setText("↑ Наверх");
        rescanBtn = new Button(this);
        rescanBtn.setText("Пересканировать");
        btns.addView(upBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        btns.addView(rescanBtn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(btns);

        TextView hint = new TextView(this);
        hint.setText("Тап по папке — открыть. Тап по файлу или долгий тап — удалить. "
                + "Яркие блоки — папки, бледные — файлы.");
        hint.setTextSize(11);
        hint.setTextColor(Color.GRAY);
        hint.setPadding(dp(12), dp(2), dp(12), dp(8));
        col.addView(hint);

        setContentView(col);

        map.setListener(new TreemapView.Listener() {
            @Override public void onTap(Node n) {
                if (n.isDir) showNode(n);
                else askDelete(n);
            }
            @Override public void onLongPress(Node n) { askDelete(n); }
        });
        upBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { goUp(); }
        });
        rescanBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { startScan(); }
        });

        updateHeader();

        if (Build.VERSION.SDK_INT >= 23 &&
                checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE)
                        != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE}, REQ_PERM);
        } else {
            startScan();
        }
    }

    @Override public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == REQ_PERM && res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) {
            startScan();
        } else {
            status.setText("Нужно разрешение на доступ к памяти, иначе сканировать нечего.");
        }
    }

    private void updateHeader() {
        try {
            StatFs st = new StatFs(Environment.getExternalStorageDirectory().getPath());
            long total = st.getTotalBytes();
            long free = st.getAvailableBytes();
            long used = total - free;
            String s = "Всего: " + Formatter.formatFileSize(this, total)
                    + "   Занято: " + Formatter.formatFileSize(this, used)
                    + "   Свободно: " + Formatter.formatFileSize(this, free);
            if (root != null) {
                s += "\nНайдено в файлах: " + Formatter.formatFileSize(this, root.size)
                        + " (остальное — система и данные приложений)";
            }
            info.setText(s);
            bar.setProgress((int) (used * 1000L / Math.max(1, total)));
        } catch (Exception e) {
            info.setText("Не удалось получить данные о памяти");
        }
    }

    private void startScan() {
        if (scanning) return;
        scanning = true;
        scanned = 0;
        rescanBtn.setEnabled(false);
        upBtn.setEnabled(false);
        root = null;
        current = null;
        map.setNode(null);
        pathView.setText("");

        final Runnable ticker = new Runnable() {
            @Override public void run() {
                if (!scanning) return;
                status.setText("Сканирование… файлов: " + scanned + "\n" + lastPath);
                handler.postDelayed(this, 300);
            }
        };
        handler.post(ticker);

        new Thread(new Runnable() {
            @Override public void run() {
                File start = Environment.getExternalStorageDirectory();
                try { start = start.getCanonicalFile(); } catch (Exception ignored) { }
                final Node r = scan(start, null);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        scanning = false;
                        rescanBtn.setEnabled(true);
                        root = r;
                        status.setText("Готово. Просмотрено файлов: " + scanned);
                        updateHeader();
                        showNode(r);
                    }
                });
            }
        }).start();
    }

    private Node scan(File f, Node parent) {
        String nm = f.getName().isEmpty() ? f.getPath() : f.getName();
        boolean dir = f.isDirectory();
        Node n = new Node(nm, f.getAbsolutePath(), dir, parent, false);
        if (dir) {
            lastPath = f.getAbsolutePath();
            File[] list = f.listFiles();
            if (list != null) {
                for (File c : list) {
                    if (isSymlink(c)) continue;
                    Node cn = scan(c, n);
                    n.children.add(cn);
                    n.size += cn.size;
                }
            }
        } else {
            n.size = f.length();
        }
        scanned++;
        return n;
    }

    private boolean isSymlink(File c) {
        try {
            return !c.getCanonicalPath().equals(c.getAbsolutePath());
        } catch (Exception e) {
            return true;
        }
    }

    private void showNode(Node n) {
        current = n;
        map.setNode(n);
        pathView.setText(n.path + "  —  " + Formatter.formatFileSize(this, n.size));
        upBtn.setEnabled(n.parent != null);
    }

    private void goUp() {
        if (current != null && current.parent != null) showNode(current.parent);
    }

    @Override public void onBackPressed() {
        if (!scanning && current != null && current.parent != null) goUp();
        else super.onBackPressed();
    }

    private void askDelete(final Node n) {
        String kind = n.isDir ? "папку со всем содержимым" : "файл";
        new AlertDialog.Builder(this)
                .setTitle(n.name)
                .setMessage(n.path + "\n\nРазмер: " + Formatter.formatFileSize(this, n.size)
                        + "\n\nУдалить " + kind + "? Это действие необратимо.")
                .setPositiveButton("Удалить", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { doDelete(n); }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void doDelete(Node n) {
        boolean ok = deleteRecursive(new File(n.path));
        if (ok) {
            n.removeFromParent();
            Toast.makeText(this, "Удалено", Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, "Удалено не полностью или нет прав", Toast.LENGTH_LONG).show();
        }
        if (current != null) showNode(current);
        updateHeader();
    }

    private boolean deleteRecursive(File f) {
        boolean ok = true;
        if (f.isDirectory() && !isSymlink(f)) {
            File[] list = f.listFiles();
            if (list != null) for (File c : list) ok &= deleteRecursive(c);
        }
        return f.delete() && ok;
    }
}
