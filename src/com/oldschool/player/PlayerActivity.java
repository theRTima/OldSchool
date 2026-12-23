package com.oldschool.player;

import android.app.Activity;
import android.content.Context;
import android.media.AudioManager;
import android.view.KeyEvent;

public abstract class PlayerActivity extends Activity {
    protected PlayerService svc;
    private boolean volumeLongPressed;

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (event.getRepeatCount() == 0) {
                volumeLongPressed = false;
                event.startTracking();
            }
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override
    public boolean onKeyLongPress(int keyCode, KeyEvent event) {
        if (svc == null) svc = PlayerService.get();
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            if (!Settings.volumeSkip(this)) return false;
            volumeLongPressed = true;
            if (svc != null) svc.next();
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (!Settings.volumeSkip(this)) return false;
            volumeLongPressed = true;
            if (svc != null) svc.prevTrack();
            return true;
        }
        return super.onKeyLongPress(keyCode, event);
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (volumeLongPressed) {
                volumeLongPressed = false;
                return true;
            }
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            int dir = keyCode == KeyEvent.KEYCODE_VOLUME_UP ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER;
            if (am != null) am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI);
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }
}
