package com.max.assistant;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.PowerManager;
import android.provider.Settings;
import androidx.core.content.ContextCompat;
import com.getcapacitor.JSObject;
import com.getcapacitor.PermissionState;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import com.getcapacitor.annotation.Permission;
import com.getcapacitor.annotation.PermissionCallback;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@CapacitorPlugin(
    name = "MaxDevice",
    permissions = {
        @Permission(
            alias = "microphone",
            strings = { Manifest.permission.RECORD_AUDIO }
        ),
        @Permission(
            alias = "phone",
            strings = { Manifest.permission.CALL_PHONE }
        )
    }
)
public class MaxDevicePlugin extends Plugin {

    @PluginMethod
    public void checkAllowances(PluginCall call) {
        Context ctx = getContext();
        JSObject ret = new JSObject();

        boolean micGranted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO)
            == PackageManager.PERMISSION_GRANTED;
        boolean phoneGranted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE)
            == PackageManager.PERMISSION_GRANTED;

        boolean overlayGranted = true;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            overlayGranted = Settings.canDrawOverlays(ctx);
        }

        boolean batteryIgnoring = true;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            batteryIgnoring = pm != null && pm.isIgnoringBatteryOptimizations(ctx.getPackageName());
        }

        ret.put("microphone", micGranted ? "granted" : "pending");
        ret.put("phone", phoneGranted ? "granted" : "pending");
        ret.put("overlay", overlayGranted ? "granted" : "pending");
        ret.put("battery", batteryIgnoring ? "granted" : "pending");
        ret.put("apps", "ready");
        call.resolve(ret);
    }

    @PluginMethod
    public void requestMicrophonePermission(PluginCall call) {
        if (getPermissionState("microphone") == PermissionState.GRANTED) {
            JSObject ret = new JSObject();
            ret.put("granted", true);
            call.resolve(ret);
            return;
        }
        requestPermissionForAlias("microphone", call, "micPermissionCallback");
    }

    @PermissionCallback
    private void micPermissionCallback(PluginCall call) {
        boolean granted = getPermissionState("microphone") == PermissionState.GRANTED;
        JSObject ret = new JSObject();
        ret.put("granted", granted);
        call.resolve(ret);
    }

    @PluginMethod
    public void requestPhonePermission(PluginCall call) {
        if (getPermissionState("phone") == PermissionState.GRANTED) {
            JSObject ret = new JSObject();
            ret.put("granted", true);
            call.resolve(ret);
            return;
        }
        requestPermissionForAlias("phone", call, "phonePermissionCallback");
    }

    @PermissionCallback
    private void phonePermissionCallback(PluginCall call) {
        boolean granted = getPermissionState("phone") == PermissionState.GRANTED;
        JSObject ret = new JSObject();
        ret.put("granted", granted);
        call.resolve(ret);
    }

    @PluginMethod
    public void openOverlaySettings(PluginCall call) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Intent intent = new Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:" + getContext().getPackageName())
            );
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(intent);
        }
        JSObject ret = new JSObject();
        ret.put("opened", true);
        call.resolve(ret);
    }

    @PluginMethod
    public void openBatteryOptimizationSettings(PluginCall call) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Intent intent = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(intent);
        }
        JSObject ret = new JSObject();
        ret.put("opened", true);
        call.resolve(ret);
    }

    @PluginMethod
    public void makeCall(PluginCall call) {
        String phoneNumber = call.getString("phoneNumber", "").trim();
        if (phoneNumber.isEmpty()) {
            call.reject("Missing phoneNumber");
            return;
        }

        Context ctx = getContext();
        boolean hasCallPerm = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE)
            == PackageManager.PERMISSION_GRANTED;

        Intent intent = new Intent(hasCallPerm ? Intent.ACTION_CALL : Intent.ACTION_DIAL);
        intent.setData(Uri.parse("tel:" + Uri.encode(phoneNumber)));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        ctx.startActivity(intent);

        JSObject ret = new JSObject();
        ret.put("action", "call");
        ret.put("target", phoneNumber);
        ret.put("direct", hasCallPerm);
        call.resolve(ret);
    }

    @PluginMethod
    public void openWhatsApp(PluginCall call) {
        String phone = call.getString("phone", "").replaceAll("[^\d]", "");
        String message = call.getString("message", "");

        try {
            String url;
            if (!phone.isEmpty()) {
                url = "https://api.whatsapp.com/send?phone=" + phone;
                if (!message.isEmpty()) {
                    url += "&text=" + URLEncoder.encode(message, StandardCharsets.UTF_8.toString());
                }
            } else {
                url = "https://api.whatsapp.com/send";
            }

            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.setPackage("com.whatsapp");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(intent);

            JSObject ret = new JSObject();
            ret.put("action", "whatsapp");
            ret.put("target", phone.isEmpty() ? "whatsapp" : phone);
            call.resolve(ret);
        } catch (Exception e) {
            Intent launch = getContext().getPackageManager().getLaunchIntentForPackage("com.whatsapp");
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(launch);
                JSObject ret = new JSObject();
                ret.put("action", "whatsapp");
                ret.put("target", phone);
                call.resolve(ret);
            } else {
                call.reject("WhatsApp is not installed or could not be opened: " + e.getMessage());
            }
        }
    }

    @PluginMethod
    public void openApp(PluginCall call) {
        String appName = call.getString("appName", "").trim().toLowerCase();
        String packageName = call.getString("packageName", "").trim();

        PackageManager pm = getContext().getPackageManager();
        Intent launchIntent = null;

        if (!packageName.isEmpty()) {
            launchIntent = pm.getLaunchIntentForPackage(packageName);
        }

        if (launchIntent == null && !appName.isEmpty()) {
            Intent queryIntent = new Intent(Intent.ACTION_MAIN, null);
            queryIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            for (android.content.pm.ResolveInfo info : pm.queryIntentActivities(queryIntent, 0)) {
                CharSequence label = info.loadLabel(pm);
                if (label != null && label.toString().toLowerCase().contains(appName)) {
                    launchIntent = pm.getLaunchIntentForPackage(info.activityInfo.packageName);
                    packageName = info.activityInfo.packageName;
                    break;
                }
            }
        }

        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(launchIntent);
            JSObject ret = new JSObject();
            ret.put("action", "open_app");
            ret.put("appName", appName);
            ret.put("packageName", packageName);
            call.resolve(ret);
        } else {
            call.reject("Could not find an installed app matching: " + (appName.isEmpty() ? packageName : appName));
        }
    }

    @PluginMethod
    public void deviceControl(PluginCall call) {
        String setting = call.getString("setting", "");
        AudioManager audio = (AudioManager) getContext().getSystemService(Context.AUDIO_SERVICE);

        switch (setting) {
            case "wifi": {
                Intent intent = new Intent(Settings.ACTION_WIFI_SETTINGS);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(intent);
                break;
            }
            case "bluetooth": {
                Intent intent = new Intent(Settings.ACTION_BLUETOOTH_SETTINGS);
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(intent);
                break;
            }
            case "volume_up": {
                if (audio != null) {
                    audio.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI);
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI);
                }
                break;
            }
            case "volume_down": {
                if (audio != null) {
                    audio.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
                    audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
                }
                break;
            }
            case "mute": {
                if (audio != null) {
                    audio.adjustStreamVolume(AudioManager.STREAM_RING, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI);
                }
                break;
            }
            default:
                call.reject("Unsupported device control: " + setting);
                return;
        }

        JSObject ret = new JSObject();
        ret.put("action", "device_setting");
        ret.put("setting", setting);
        call.resolve(ret);
    }
}
