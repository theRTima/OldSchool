package com.oldschool.player;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;

public class TracksActivity extends PlayerActivity {
    private static final int[] SORT_NAMES = {R.string.sort_title, R.string.sort_artist, R.string.sort_album, R.string.sort_length};

    private final Handler handler = new Handler();
    private TrackAdapter adapter;
    private TextView header;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_tracks);
        header = (TextView) findViewById(R.id.album_name);
        ListView list = (ListView) findViewById(R.id.list);
        adapter = new TrackAdapter(LayoutInflater.from(this));
        list.setAdapter(adapter);
        attachQueueMenu(list, adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                Intent i = new Intent(TracksActivity.this, PlayerService.class);
                i.setAction(PlayerService.ACTION_PLAY);
                i.putExtra(PlayerService.EXTRA_ALL, true);
                i.putExtra(PlayerService.EXTRA_INDEX, position);
                startService(i);
                startActivity(new Intent(TracksActivity.this, NowPlayingActivity.class));
            }
        });
        header.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                int next = (Settings.trackSort(TracksActivity.this) + 1) % SORT_NAMES.length;
                Settings.setTrackSort(TracksActivity.this, next);
                reload();
            }
        });
        reload();
    }

    @Override
    protected void onResume() {
        super.onResume();
        svc = PlayerService.get();
    }

    private void reload() {
        int mode = Settings.trackSort(this);
        header.setText(getString(R.string.sort_header, getString(SORT_NAMES[mode])));
        ArrayList<Track> lib = MusicLibrary.cached();
        if (lib == null) {
            Bg.run(new Runnable() {
                public void run() {
                    MusicLibrary.get(getApplicationContext());
                    handler.post(new Runnable() {
                        public void run() {
                            show();
                        }
                    });
                }
            });
            return;
        }
        show();
    }

    private void show() {
        ArrayList<Track> lib = MusicLibrary.cached();
        if (lib == null) return;
        adapter.setTracks(MusicLibrary.sortedBy(lib, Settings.trackSort(this)));
    }
}
