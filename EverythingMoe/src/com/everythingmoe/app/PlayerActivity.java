package com.everythingmoe.app;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

/**
 * The launcher entry the system opens for picture-in-picture: it brings the player that is
 * already running back to the front, keeping the video exactly where it was.
 */
public class PlayerActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Player.current == null) {
            finish();
            return;
        }
        final Handler handler = new Handler(Looper.getMainLooper());
        handler.post(new Runnable() {
            @Override
            public void run() {
                Class<?> target = Player.kind == Player.VIDEO && !Player.audioOnly
                        ? VideoPlayerActivity.class : MusicPlayerActivity.class;
                android.content.Intent intent = new android.content.Intent(PlayerActivity.this,
                        target);
                intent.addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP
                        | android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP);
                startActivity(intent);
                overridePendingTransition(0, 0);
                finish();
            }
        });
    }
}
