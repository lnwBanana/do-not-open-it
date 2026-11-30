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

import java.io.OutputStream;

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
}
