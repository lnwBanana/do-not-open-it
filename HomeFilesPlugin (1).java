package __PKG__;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Base64;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import com.getcapacitor.JSArray;
import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * เขียนไฟล์ลง Documents/<folder>/<name> ผ่าน MediaStore
 * ไม่ต้องขอสิทธิ์จัดการไฟล์ใดๆ (Android 10+)
 * เรียกจากหน้าเว็บ: Capacitor.Plugins.HomeFiles.write({folder,name,mime,base64})
 */
@CapacitorPlugin(name = "HomeFiles")
public class HomeFilesPlugin extends Plugin {

    private void done(PluginCall call, boolean ok, String err) {
        JSObject r = new JSObject();
        r.put("ok", ok);
        if (err != null) r.put("error", err);
        call.resolve(r);
    }

    @PluginMethod
    public void write(PluginCall call) {
        String folder = call.getString("folder", "");
        String name = call.getString("name");
        String mime = call.getString("mime", "application/octet-stream");
        String b64 = call.getString("base64", "");
        if (name == null || name.isEmpty()) { done(call, false, "no name"); return; }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) { done(call, false, "android<10"); return; }

        try {
            folder = folder.replace("\\", "/").replace("..", "");
            while (folder.startsWith("/")) folder = folder.substring(1);
            while (folder.endsWith("/")) folder = folder.substring(0, folder.length() - 1);
            name = name.replace("/", "_").replace("\\", "_");

            String rel = "Documents/" + (folder.isEmpty() ? "" : folder + "/");
            byte[] data = Base64.decode(b64, Base64.DEFAULT);
            ContentResolver cr = getContext().getContentResolver();
            Uri col = MediaStore.Files.getContentUri("external");

            // ถ้ามีไฟล์ชื่อเดิมที่แอปนี้สร้างไว้ ให้เขียนทับ ไม่สร้างซ้ำเป็น (1)
            Uri uri = null;
            Cursor c = cr.query(col,
                    new String[]{MediaStore.MediaColumns._ID},
                    MediaStore.MediaColumns.RELATIVE_PATH + "=? AND " + MediaStore.MediaColumns.DISPLAY_NAME + "=?",
                    new String[]{rel, name}, null);
            if (c != null) {
                try { if (c.moveToFirst()) uri = ContentUris.withAppendedId(col, c.getLong(0)); }
                finally { c.close(); }
            }
            if (uri == null) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, rel);
                uri = cr.insert(col, v);
            }
            if (uri == null) { done(call, false, "insert failed"); return; }

            OutputStream os = cr.openOutputStream(uri, "wt");
            if (os == null) { done(call, false, "no stream"); return; }
            try { os.write(data); os.flush(); } finally { os.close(); }
            done(call, true, null);
        } catch (Exception e) {
            done(call, false, String.valueOf(e.getMessage()));
        }
    }

    // ---------- สิทธิ์ ----------
    @PluginMethod
    public void status(PluginCall c) {
        JSObject r = new JSObject();
        r.put("all", Build.VERSION.SDK_INT >= 30 && Environment.isExternalStorageManager());
        r.put("overlay", Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(getContext()));
        c.resolve(r);
    }

    private void openSettings(String action) {
        try {
            Intent i = new Intent(action, Uri.parse("package:" + getContext().getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(i);
        } catch (Exception e) {
            try {
                Intent i = new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(i);
            } catch (Exception x) { }
        }
    }

    @PluginMethod
    public void askAll(PluginCall c) {
        if (Build.VERSION.SDK_INT >= 30) openSettings(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION);
        c.resolve();
    }

    @PluginMethod
    public void askOverlay(PluginCall c) {
        openSettings(Settings.ACTION_MANAGE_OVERLAY_PERMISSION);
        c.resolve();
    }

    // ---------- อ่านโฟลเดอร์ (ต้องได้สิทธิ์จัดการไฟล์) ----------
    private File docs(String folder) {
        folder = folder == null ? "" : folder.replace("..", "");
        return new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), folder);
    }

    @PluginMethod
    public void list(PluginCall c) {
        JSObject r = new JSObject();
        try {
            File[] fs = docs(c.getString("folder", "")).listFiles();
            JSArray a = new JSArray();
            if (fs != null) for (File f : fs) {
                JSObject o = new JSObject();
                o.put("name", f.getName()); o.put("dir", f.isDirectory());
                o.put("size", f.length()); o.put("mtime", f.lastModified());
                a.put(o);
            }
            r.put("ok", fs != null); r.put("files", a);
        } catch (Exception e) { r.put("ok", false); }
        c.resolve(r);
    }

    @PluginMethod
    public void read(PluginCall c) {
        JSObject r = new JSObject();
        try {
            File f = new File(docs(c.getString("folder", "")), c.getString("name", ""));
            byte[] b = new byte[(int) Math.min(f.length(), 20000)];
            FileInputStream in = new FileInputStream(f);
            try { int n = 0; while (n < b.length) { int k = in.read(b, n, b.length - n); if (k < 0) break; n += k; } } finally { in.close(); }
            r.put("ok", true); r.put("text", new String(b, "UTF-8"));
        } catch (Exception e) { r.put("ok", false); }
        c.resolve(r);
    }

    // ---------- ฟองลอยทับแอปอื่น ----------
    private View bubble;
    private WindowManager wm;
    private final Handler hd = new Handler(Looper.getMainLooper());
    private Runnable poll;

    private int dp(int v) { return (int) (v * getContext().getResources().getDisplayMetrics().density); }

    private void removeBubble() {
        if (poll != null) { hd.removeCallbacks(poll); poll = null; }
        try { if (bubble != null && wm != null) wm.removeView(bubble); } catch (Exception e) { }
        bubble = null;
    }

    @PluginMethod
    public void bubbleStop(PluginCall c) {
        hd.post(new Runnable() { public void run() { removeBubble(); } });
        c.resolve();
    }

    @PluginMethod
    public void takePending(PluginCall c) {
        SharedPreferences sp = getContext().getSharedPreferences("hf", Context.MODE_PRIVATE);
        JSObject r = new JSObject();
        r.put("found", sp.getBoolean("found", false));
        sp.edit().putBoolean("found", false).apply();
        c.resolve(r);
    }

    @PluginMethod
    public void bubbleStart(final PluginCall c) {
        final List<String> lines = new ArrayList<String>();
        try { JSArray ja = c.getArray("lines"); for (int i = 0; i < ja.length(); i++) lines.add(ja.getString(i)); } catch (Exception e) { }
        if (lines.isEmpty()) lines.add("...");
        final String first = c.getString("first", "ฉันอยู่ข้างๆ นะ");
        final String wf = c.getString("watchFolder", ""), wn = c.getString("watchName", ""), ws = c.getString("watchSay", "");
        final Context ctx = getContext();
        if (Build.VERSION.SDK_INT >= 23 && !Settings.canDrawOverlays(ctx)) {
            JSObject r = new JSObject(); r.put("ok", false); c.resolve(r); return;
        }
        hd.post(new Runnable() { public void run() {
            try {
                removeBubble();
                wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
                LinearLayout box = new LinearLayout(ctx);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setPadding(dp(14), dp(12), dp(14), dp(10));
                GradientDrawable bg = new GradientDrawable();
                bg.setColor(0xF5FFFFFF); bg.setCornerRadius(dp(18)); bg.setStroke(dp(1), 0xFFDDE0E7);
                box.setBackground(bg);
                final TextView tv = new TextView(ctx);
                tv.setTextColor(0xFF2E3038); tv.setTextSize(15); tv.setText(first);
                box.addView(tv);
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                final int[] idx = {0};
                Button b1 = new Button(ctx); b1.setAllCaps(false); b1.setText("ขอใบ้");
                Button b2 = new Button(ctx); b2.setAllCaps(false); b2.setText("เจอแล้ว");
                Button b3 = new Button(ctx); b3.setAllCaps(false); b3.setText("×");
                row.addView(b1); row.addView(b2); row.addView(b3);
                box.addView(row);
                b1.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    tv.setText(lines.get(Math.min(idx[0], lines.size() - 1))); idx[0]++; } });
                b2.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
                    ctx.getSharedPreferences("hf", Context.MODE_PRIVATE).edit().putBoolean("found", true).apply();
                    try {
                        Intent i = ctx.getPackageManager().getLaunchIntentForPackage(ctx.getPackageName());
                        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
                        ctx.startActivity(i);
                    } catch (Exception e) { }
                    removeBubble(); } });
                b3.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { removeBubble(); } });
                int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
                final WindowManager.LayoutParams lp = new WindowManager.LayoutParams(dp(270), WindowManager.LayoutParams.WRAP_CONTENT,
                        type, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
                lp.gravity = Gravity.TOP | Gravity.START; lp.x = dp(16); lp.y = dp(140);
                final float[] d = new float[4];
                tv.setOnTouchListener(new View.OnTouchListener() { public boolean onTouch(View v, MotionEvent e) {
                    if (e.getAction() == MotionEvent.ACTION_DOWN) { d[0] = e.getRawX(); d[1] = e.getRawY(); d[2] = lp.x; d[3] = lp.y; }
                    else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                        lp.x = (int) (d[2] + e.getRawX() - d[0]); lp.y = (int) (d[3] + e.getRawY() - d[1]);
                        try { wm.updateViewLayout(bubble, lp); } catch (Exception x) { }
                    }
                    return true; } });
                bubble = box;
                wm.addView(box, lp);
                if (!wn.isEmpty()) {
                    final File wf2 = new File(docs(wf), wn);
                    final long[] t0 = {wf2.lastModified()};
                    poll = new Runnable() { public void run() {
                        if (bubble == null) return;
                        long t = wf2.lastModified();
                        if (t != t0[0]) { t0[0] = t; tv.setText(ws); }
                        hd.postDelayed(this, 2000); } };
                    hd.postDelayed(poll, 2000);
                }
                JSObject r = new JSObject(); r.put("ok", true); c.resolve(r);
            } catch (Exception e) {
                JSObject r = new JSObject(); r.put("ok", false); r.put("error", String.valueOf(e.getMessage())); c.resolve(r);
            }
        } });
    }
}
