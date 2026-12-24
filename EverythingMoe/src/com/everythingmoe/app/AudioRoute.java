package com.everythingmoe.app;

import android.content.Context;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;

/** Tells which device is playing the sound: the phone speaker, wired headphones, Bluetooth or USB. */
final class AudioRoute {

    private AudioRoute() {
    }

    private static int activeType(Context context) {
        try {
            AudioManager manager = (AudioManager) context.getApplicationContext()
                    .getSystemService(Context.AUDIO_SERVICE);
            if (manager == null) {
                return AudioDeviceInfo.TYPE_UNKNOWN;
            }
            AudioDeviceInfo[] devices = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
            int fallback = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER;
            for (AudioDeviceInfo device : devices) {
                int type = device.getType();
                if (type == AudioDeviceInfo.TYPE_WIRED_HEADSET
                        || type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                        || type == AudioDeviceInfo.TYPE_USB_HEADSET
                        || type == AudioDeviceInfo.TYPE_USB_DEVICE
                        || type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                        || type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                        || type == AudioDeviceInfo.TYPE_BLE_HEADSET
                        || type == AudioDeviceInfo.TYPE_BLE_SPEAKER
                        || type == AudioDeviceInfo.TYPE_LINE_ANALOG) {
                    return type;
                }
                if (type != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                    fallback = type;
                }
            }
            return fallback;
        } catch (Throwable bad) {
            return AudioDeviceInfo.TYPE_UNKNOWN;
        }
    }

    /** True when the sound leaves through headphones, earbuds, Bluetooth or USB. */
    static boolean external(Context context) {
        int type = activeType(context);
        return type == AudioDeviceInfo.TYPE_WIRED_HEADSET
                || type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                || type == AudioDeviceInfo.TYPE_USB_HEADSET
                || type == AudioDeviceInfo.TYPE_USB_DEVICE
                || type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP
                || type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                || type == AudioDeviceInfo.TYPE_BLE_HEADSET
                || type == AudioDeviceInfo.TYPE_BLE_SPEAKER
                || type == AudioDeviceInfo.TYPE_LINE_ANALOG;
    }

    static String label(Context context) {
        int type = activeType(context);
        if (type == AudioDeviceInfo.TYPE_WIRED_HEADSET || type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
                || type == AudioDeviceInfo.TYPE_LINE_ANALOG) {
            return "Wired headphones";
        }
        if (type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO
                || type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER) {
            return "Bluetooth audio";
        }
        if (type == AudioDeviceInfo.TYPE_USB_HEADSET || type == AudioDeviceInfo.TYPE_USB_DEVICE) {
            return "USB audio";
        }
        return "Phone speaker";
    }

    /** Calls back on the main thread each time a headphone, Bluetooth or USB device is plugged or unplugged. */
    static AudioDeviceCallback watch(Context context, final Runnable changed) {
        AudioDeviceCallback callback = new AudioDeviceCallback() {
            @Override
            public void onAudioDevicesAdded(AudioDeviceInfo[] addedDevices) {
                changed.run();
            }

            @Override
            public void onAudioDevicesRemoved(AudioDeviceInfo[] removedDevices) {
                changed.run();
            }
        };
        try {
            AudioManager manager = (AudioManager) context.getApplicationContext()
                    .getSystemService(Context.AUDIO_SERVICE);
            if (manager != null) {
                manager.registerAudioDeviceCallback(callback, new Handler(Looper.getMainLooper()));
            }
        } catch (Throwable bad) {
        }
        return callback;
    }
}
