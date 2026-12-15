package com.everythingmoe.app;

import android.content.Context;

/**
 * One place that decides what the lock screen and the shade show. A video on screen owns
 * the notification through PlaybackService; everything else that plays sound goes through
 * the music service.
 */
final class Playing {

    private Playing() {
    }

    static void start(Context context) {
        if (Player.kind == Player.MUSIC || (Player.kind == Player.VIDEO && Player.audioOnly)) {
            MusicService.start(context);
        } else if (Player.kind == Player.VIDEO) {
            PlaybackService.start(context, Player.current == null ? "" : Player.current.title);
        }
    }

    static void update(Context context) {
        if (Player.kind == Player.MUSIC || (Player.kind == Player.VIDEO && Player.audioOnly)) {
            MusicService.update(context);
        } else if (Player.kind == Player.VIDEO) {
            PlaybackService.update(Player.current == null ? "" : Player.current.title,
                    Brand.appName(context), "", Player.position, Player.duration, Player.playing);
        }
    }

    static void stop(Context context) {
        try {
            PlaybackService.stop(context);
            MusicService.stop(context);
        } catch (Throwable ignored) {
        }
    }
}
