package com.oldschool.player;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.view.ContextMenu;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ListView;
import android.widget.Toast;

public abstract class PlayerActivity extends Activity {
    private static final int MENU_NOW_PLAYING = 100;
    private static final int MENU_SETTINGS = 101;
    private static final int MENU_CLEAR_QUEUE = 102;
    private static final int MENU_SERVERS = 103;
    private static final int CTX_PLAY_NEXT = 200;
    private static final int CTX_QUEUE = 201;

    protected PlayerService svc;
    private boolean volumeLongPressed;
    private TrackAdapter menuAdapter;

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, MENU_NOW_PLAYING, 0, getString(R.string.menu_now_playing));
        if (!(this instanceof SettingsActivity)) {
            menu.add(0, MENU_SETTINGS, 1, getString(R.string.settings));
            menu.add(0, MENU_SERVERS, 2, getString(R.string.servers));
        }
        PlayerService s = PlayerService.get();
        if (s != null && s.queueSize() > 0) {
            menu.add(0, MENU_CLEAR_QUEUE, 3, getString(R.string.clear_queue));
        }
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == MENU_NOW_PLAYING) {
            startActivity(new Intent(this, NowPlayingActivity.class));
            return true;
        }
        if (item.getItemId() == MENU_SETTINGS) {
            startActivity(new Intent(this, SettingsActivity.class));
            return true;
        }
        if (item.getItemId() == MENU_SERVERS) {
            startActivity(new Intent(this, ServersActivity.class));
            return true;
        }
        if (item.getItemId() == MENU_CLEAR_QUEUE) {
            PlayerService s = PlayerService.get();
            if (s != null) s.clearQueue();
            Toast.makeText(this, R.string.queue_cleared, Toast.LENGTH_SHORT).show();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    protected void attachQueueMenu(ListView list, TrackAdapter adapter) {
        menuAdapter = adapter;
        list.setOnCreateContextMenuListener(new View.OnCreateContextMenuListener() {
            public void onCreateContextMenu(ContextMenu menu, View v, ContextMenu.ContextMenuInfo menuInfo) {
                menu.add(0, CTX_PLAY_NEXT, 0, getString(R.string.play_next));
                menu.add(0, CTX_QUEUE, 1, getString(R.string.add_to_queue));
            }
        });
    }

    @Override
    public boolean onContextItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id != CTX_PLAY_NEXT && id != CTX_QUEUE) return super.onContextItemSelected(item);
        if (menuAdapter == null) return super.onContextItemSelected(item);
        AdapterView.AdapterContextMenuInfo info = (AdapterView.AdapterContextMenuInfo) item.getMenuInfo();
        Track t = info != null ? menuAdapter.getTrack(info.position) : null;
        if (t == null) return true;
        Intent i = new Intent(this, PlayerService.class);
        i.setAction(PlayerService.ACTION_ENQUEUE);
        i.putExtra(PlayerService.EXTRA_PATH, t.path);
        i.putExtra(PlayerService.EXTRA_NEXT, id == CTX_PLAY_NEXT);
        startService(i);
        Toast.makeText(this, id == CTX_PLAY_NEXT ? R.string.queued_next : R.string.queued_end, Toast.LENGTH_SHORT).show();
        return true;
    }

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
