package com.local.whiteboard;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.MediaRecorder;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.util.DisplayMetrics;
import androidx.core.content.ContextCompat;
import java.io.File;

public class ScreenRecordService extends Service {
    static volatile boolean running = false;
    static volatile boolean lastOk = false;
    static volatile String lastInfo = "";

    private static final String CHANNEL = "wb_record";
    private MediaProjection mp;
    private MediaProjection.Callback cb;
    private VirtualDisplay vd;
    private MediaRecorder rec;
    private Uri outUri;
    private ParcelFileDescriptor pfd;
    private File outFile;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            running = false;
            stopSelf();
            return START_NOT_STICKY;
        }
        if ("STOP".equals(intent.getAction())) {
            finish();
            return START_NOT_STICKY;
        }
        if (rec != null) return START_NOT_STICKY;
        startFg();
        try {
            @SuppressWarnings("deprecation")
            Intent data = intent.getParcelableExtra("data");
            begin(intent.getIntExtra("code", 0), data);
        } catch (Exception e) {
            cleanup();
            discardOutput();
            running = false;
            lastOk = false;
            lastInfo = String.valueOf(e);
            stopForeground(true);
            stopSelf();
        }
        return START_NOT_STICKY;
    }

    private void startFg() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                new NotificationChannel(CHANNEL, "Screen recording", NotificationManager.IMPORTANCE_LOW));
            b = new Notification.Builder(this, CHANNEL);
        } else {
            b = new Notification.Builder(this);
        }
        Notification n = b
            .setContentTitle("جارٍ تسجيل السبورة")
            .setContentText("افتح التطبيق واضغط إيقاف لإنهاء التسجيل")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .build();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(1, n);
        }
    }

    private void begin(int code, Intent data) throws Exception {
        MediaProjectionManager m = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
        mp = m.getMediaProjection(code, data);
        cb = new MediaProjection.Callback() {
            @Override
            public void onStop() {
                finish();
            }
        };
        mp.registerCallback(cb, new Handler(Looper.getMainLooper()));

        DisplayMetrics dm = getResources().getDisplayMetrics();
        int w = dm.widthPixels, h = dm.heightPixels;
        float k = Math.min(1f, 1280f / Math.max(w, h));
        w = ((int) (w * k)) / 2 * 2;
        h = ((int) (h * k)) / 2 * 2;

        boolean mic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED;

        rec = new MediaRecorder();
        if (mic) rec.setAudioSource(MediaRecorder.AudioSource.MIC);
        rec.setVideoSource(MediaRecorder.VideoSource.SURFACE);
        rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);

        String name = "whiteboard-" + System.currentTimeMillis() + ".mp4";
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Video.Media.DISPLAY_NAME, name);
            v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
            v.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Whiteboard");
            v.put(MediaStore.Video.Media.IS_PENDING, 1);
            outUri = getContentResolver()
                .insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v);
            pfd = getContentResolver().openFileDescriptor(outUri, "w");
            rec.setOutputFile(pfd.getFileDescriptor());
        } else {
            File dir = getExternalFilesDir(Environment.DIRECTORY_MOVIES);
            outFile = new File(dir, name);
            rec.setOutputFile(outFile.getAbsolutePath());
        }

        rec.setVideoEncoder(MediaRecorder.VideoEncoder.H264);
        if (mic) {
            rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            rec.setAudioEncodingBitRate(128000);
            rec.setAudioSamplingRate(44100);
        }
        rec.setVideoSize(w, h);
        rec.setVideoFrameRate(30);
        rec.setVideoEncodingBitRate(5_000_000);
        rec.prepare();

        vd = mp.createVirtualDisplay(
            "whiteboard", w, h, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, rec.getSurface(), null, null);
        rec.start();
    }

    private void finish() {
        if (rec == null) {
            running = false;
            stopForeground(true);
            stopSelf();
            return;
        }
        boolean saved = false;
        try {
            rec.stop();
            saved = true;
        } catch (Exception e) {
            saved = false;
        }
        cleanup();
        String info = "";
        if (Build.VERSION.SDK_INT >= 29 && outUri != null) {
            if (saved) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Video.Media.IS_PENDING, 0);
                getContentResolver().update(outUri, v, null, null);
                info = "Movies/Whiteboard";
            } else {
                discardOutput();
            }
        } else if (outFile != null) {
            if (saved) info = outFile.getAbsolutePath();
            else outFile.delete();
        }
        lastOk = saved;
        lastInfo = info;
        running = false;
        stopForeground(true);
        stopSelf();
    }

    private void discardOutput() {
        try {
            if (outUri != null) getContentResolver().delete(outUri, null, null);
            if (outFile != null) outFile.delete();
        } catch (Exception ignored) {
        }
    }

    private void cleanup() {
        try { if (rec != null) rec.release(); } catch (Exception ignored) { }
        rec = null;
        try { if (vd != null) vd.release(); } catch (Exception ignored) { }
        vd = null;
        try {
            if (mp != null) {
                if (cb != null) mp.unregisterCallback(cb);
                mp.stop();
            }
        } catch (Exception ignored) { }
        mp = null;
        try { if (pfd != null) pfd.close(); } catch (Exception ignored) { }
        pfd = null;
    }
}
