package com.oldschool.player;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;

public class AlbumActivity extends PlayerActivity {
    public static final String EXTRA_ALBUM = "album";

    private Album album;
    private TrackAdapter adapter;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String path = getIntent().getStringExtra(EXTRA_ALBUM);
        ArrayList<Album> albums = MusicLibrary.albumsCached();
        if (albums != null) {
            for (int i = 0; i < albums.size(); i++) {
                if (albums.get(i).path.equals(path)) {
                    album = albums.get(i);
                    break;
                }
            }
        }
        if (album == null) {
            finish();
            return;
        }
        setContentView(R.layout.activity_album);
        ((TextView) findViewById(R.id.album_name)).setText(album.name);
        ListView list = (ListView) findViewById(R.id.list);
        adapter = new TrackAdapter(LayoutInflater.from(this));
        list.setAdapter(adapter);
        attachQueueMenu(list, adapter);
        adapter.setTracks(album.tracks);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                Intent i = new Intent(AlbumActivity.this, PlayerService.class);
                i.setAction(PlayerService.ACTION_PLAY);
                i.putExtra(PlayerService.EXTRA_ALBUM, album.path);
                i.putExtra(PlayerService.EXTRA_INDEX, position);
                startService(i);
                startActivity(new Intent(AlbumActivity.this, NowPlayingActivity.class));
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        svc = PlayerService.get();
    }
}
