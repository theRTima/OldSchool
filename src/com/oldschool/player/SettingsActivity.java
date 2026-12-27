package com.oldschool.player;

import android.os.Bundle;
import android.os.Handler;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.RadioGroup;
import android.widget.TextView;

import java.util.ArrayList;

public class SettingsActivity extends PlayerActivity {
    private final Handler handler = new Handler();
    private TextView status;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        status = (TextView) findViewById(R.id.status);

        RadioGroup viewGroup = (RadioGroup) findViewById(R.id.view_group);
        viewGroup.check(Settings.view(this) == Settings.VIEW_GRID ? R.id.view_grid : R.id.view_list);
        viewGroup.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                Settings.setView(SettingsActivity.this, checkedId == R.id.view_grid ? Settings.VIEW_GRID : Settings.VIEW_LIST);
            }
        });

        RadioGroup colsGroup = (RadioGroup) findViewById(R.id.grid_cols_group);
        int cols = Settings.gridCols(this);
        colsGroup.check(cols == 3 ? R.id.grid_cols_3 : cols == 4 ? R.id.grid_cols_4 : R.id.grid_cols_2);
        colsGroup.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                int n = checkedId == R.id.grid_cols_3 ? 3 : checkedId == R.id.grid_cols_4 ? 4 : 2;
                Settings.setGridCols(SettingsActivity.this, n);
            }
        });

        CheckBox lock = (CheckBox) findViewById(R.id.lock_screen);
        lock.setChecked(Settings.lockScreen(this));
        lock.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                Settings.setLockScreen(SettingsActivity.this, checked);
            }
        });

        CheckBox shuffle = (CheckBox) findViewById(R.id.shuffle);
        shuffle.setChecked(Settings.shuffle(this));
        shuffle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                Settings.setShuffle(SettingsActivity.this, checked);
            }
        });

        CheckBox volumeSkip = (CheckBox) findViewById(R.id.volume_skip);
        volumeSkip.setChecked(Settings.volumeSkip(this));
        volumeSkip.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                Settings.setVolumeSkip(SettingsActivity.this, checked);
            }
        });

        CheckBox keepAlive = (CheckBox) findViewById(R.id.keep_alive);
        keepAlive.setChecked(Settings.keepAlive(this));
        keepAlive.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(CompoundButton b, boolean checked) {
                Settings.setKeepAlive(SettingsActivity.this, checked);
            }
        });

        RadioGroup repeatGroup = (RadioGroup) findViewById(R.id.repeat_group);
        int rep = Settings.repeat(this);
        repeatGroup.check(rep == Settings.REPEAT_OFF ? R.id.repeat_off : rep == Settings.REPEAT_ONE ? R.id.repeat_one : R.id.repeat_all);
        repeatGroup.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                int mode = checkedId == R.id.repeat_off ? Settings.REPEAT_OFF
                        : checkedId == R.id.repeat_one ? Settings.REPEAT_ONE : Settings.REPEAT_ALL;
                Settings.setRepeat(SettingsActivity.this, mode);
            }
        });

        RadioGroup streamGroup = (RadioGroup) findViewById(R.id.stream_quality_group);
        int sq = Settings.streamQuality(this);
        streamGroup.check(sq == RemoteFiles.QUALITY_NATIVE ? R.id.stream_native
                : sq == RemoteFiles.QUALITY_FAST ? R.id.stream_fast : R.id.stream_mid);
        streamGroup.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                int quality = checkedId == R.id.stream_native ? RemoteFiles.QUALITY_NATIVE
                        : checkedId == R.id.stream_fast ? RemoteFiles.QUALITY_FAST : RemoteFiles.QUALITY_MID;
                Settings.setStreamQuality(SettingsActivity.this, quality);
            }
        });

        RadioGroup downloadGroup = (RadioGroup) findViewById(R.id.download_quality_group);
        int dq = Settings.downloadQuality(this);
        downloadGroup.check(dq == RemoteFiles.QUALITY_NATIVE ? R.id.download_native
                : dq == RemoteFiles.QUALITY_FAST ? R.id.download_fast : R.id.download_mid);
        downloadGroup.setOnCheckedChangeListener(new RadioGroup.OnCheckedChangeListener() {
            public void onCheckedChanged(RadioGroup group, int checkedId) {
                int quality = checkedId == R.id.download_native ? RemoteFiles.QUALITY_NATIVE
                        : checkedId == R.id.download_fast ? RemoteFiles.QUALITY_FAST : RemoteFiles.QUALITY_MID;
                Settings.setDownloadQuality(SettingsActivity.this, quality);
            }
        });

        Button rescan = (Button) findViewById(R.id.rescan);
        rescan.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                rescan();
            }
        });
    }

    private void rescan() {
        status.setText(R.string.scanning);
        MusicLibrary.reset(this);
        Covers.clear();
        AlbumArt.clear();
        RemoteCovers.clear();
        Bg.run(new Runnable() {
            public void run() {
                final int albums = MusicLibrary.albums(SettingsActivity.this).size();
                ArrayList<Track> tracks = MusicLibrary.cached();
                final int count = tracks != null ? tracks.size() : 0;
                handler.post(new Runnable() {
                    public void run() {
                        String t = getResources().getQuantityString(R.plurals.track_count, count, count);
                        String a = getResources().getQuantityString(R.plurals.album_count, albums, albums);
                        status.setText(t + ", " + a);
                    }
                });
            }
        });
    }
}
