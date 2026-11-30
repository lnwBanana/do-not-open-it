#!/usr/bin/env bash
# รันหลังมีโฟลเดอร์ android/ แล้ว (หลัง npx cap add android หรือ npx cap sync)
# ใส่ปลั๊กอิน HomeFiles และลงทะเบียนใน MainActivity ให้อัตโนมัติ
set -euo pipefail
GRADLE=android/app/build.gradle
[ -f "$GRADLE" ] || { echo "ไม่พบ $GRADLE (ยังไม่มีโฟลเดอร์ android?)"; exit 1; }
PKG=$(grep -E "applicationId|namespace" "$GRADLE" | head -1 | sed -E "s/.*[\"']([^\"']+)[\"'].*/\1/")
[ -n "$PKG" ] || { echo "หา package ไม่เจอ"; exit 1; }
DIR=android/app/src/main/java/$(echo "$PKG" | tr . /)
mkdir -p "$DIR"
sed "s/__PKG__/$PKG/" HomeFilesPlugin.java > "$DIR/HomeFilesPlugin.java"
cat > "$DIR/MainActivity.java" <<EOF
package $PKG;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(HomeFilesPlugin.class);
        super.onCreate(savedInstanceState);
    }
}
EOF
echo "ใส่ HomeFiles ให้ package $PKG เรียบร้อย"
