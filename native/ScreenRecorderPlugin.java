package com.local.whiteboard;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.projection.MediaProjectionManager;
import androidx.activity.result.ActivityResult;
import androidx.core.content.ContextCompat;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.ActivityCallback;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;

@CapacitorPlugin(
    name = "ScreenRecorder",
    permissions = { @Permission(strings = { Manifest.permission.RECORD_AUDIO }, alias = "mic") }
)
public class ScreenRecorderPlugin extends Plugin {

    @PluginMethod
    public void start(PluginCall call) {
        if (ScreenRecordService.running) {
            call.reject("already recording");
            return;
        }
        if (getPermissionState("mic") != PermissionState.GRANTED) {
            requestPermissionForAlias("mic", call, "afterMic");
            return;
        }
        askProjection(call);
    }

    @PermissionCallback
    private void afterMic(PluginCall call) {
        // record even if the microphone was denied (video only)
        askProjection(call);
    }

    private void askProjection(PluginCall call) {
        MediaProjectionManager m =
            (MediaProjectionManager) getContext().getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        startActivityForResult(call, m.createScreenCaptureIntent(), "projectionResult");
    }

    @ActivityCallback
    private void projectionResult(PluginCall call, ActivityResult result) {
        if (call == null) return;
        if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null) {
            call.reject("denied");
            return;
        }
        ScreenRecordService.running = true;
        ScreenRecordService.lastOk = false;
        ScreenRecordService.lastInfo = "";
        Intent i = new Intent(getContext(), ScreenRecordService.class);
        i.setAction("START");
        i.putExtra("code", result.getResultCode());
        i.putExtra("data", result.getData());
        ContextCompat.startForegroundService(getContext(), i);
        call.resolve();
    }

    @PluginMethod
    public void stop(PluginCall call) {
        Intent i = new Intent(getContext(), ScreenRecordService.class);
        i.setAction("STOP");
        getContext().startService(i);
        call.resolve();
    }

    @PluginMethod
    public void status(PluginCall call) {
        JSObject o = new JSObject();
        o.put("running", ScreenRecordService.running);
        o.put("ok", ScreenRecordService.lastOk);
        o.put("info", ScreenRecordService.lastInfo == null ? "" : ScreenRecordService.lastInfo);
        call.resolve(o);
    }
}
