// Adds the native screen-recording plugin to the generated android/ project (safe to run more than once)
const fs = require('fs'), path = require('path');
const root = process.cwd();
const pkgDir = path.join(root, 'android/app/src/main/java/com/local/whiteboard');
const manifest = path.join(root, 'android/app/src/main/AndroidManifest.xml');
if (!fs.existsSync(manifest)) { console.error('android/ not found. Run: npx cap add android'); process.exit(1); }

fs.mkdirSync(pkgDir, { recursive: true });
for (const f of ['ScreenRecorderPlugin.java', 'ScreenRecordService.java'])
  fs.copyFileSync(path.join(root, 'native', f), path.join(pkgDir, f));

fs.writeFileSync(path.join(pkgDir, 'MainActivity.java'), `package com.local.whiteboard;

import android.os.Bundle;
import com.getcapacitor.BridgeActivity;

public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle savedInstanceState) {
        registerPlugin(ScreenRecorderPlugin.class);
        super.onCreate(savedInstanceState);
    }
}
`);

let m = fs.readFileSync(manifest, 'utf8');
if (!m.includes('ScreenRecordService')) {
  m = m.replace('</application>',
    '    <service android:name=".ScreenRecordService" android:exported="false" android:foregroundServiceType="mediaProjection" />\n    </application>\n' +
    '    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />\n' +
    '    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_MEDIA_PROJECTION" />\n' +
    '    <uses-permission android:name="android.permission.RECORD_AUDIO" />');
  fs.writeFileSync(manifest, m);
}
console.log('Screen recorder plugin added.');
