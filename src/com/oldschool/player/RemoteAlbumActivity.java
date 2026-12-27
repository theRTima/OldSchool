package com.oldschool.player;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;

public class RemoteAlbumActivity extends PlayerActivity {
    public static final String EXTRA_SERVER = "server";
    public static final String EXTRA_ID = "id";
    public static final String EXTRA_NAME = "name";
    public static final String EXTRA_ARTIST = "artist";
    public static final String EXTRA_COVER = "cover";

    private static final int MENU_REFRESH = 110;

    private final Handler handler = new Handler();
    private final ArrayList<Track> tracks = new ArrayList<Track>();
    private Server server;
    private SubsonicClient client;
    private RemoteAlbum album;
    private TextView status;
    private ImageView cover;
    private TrackAdapter adapter;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        server = Servers.find(this, getIntent().getStringExtra(EXTRA_SERVER));
        if (server == null) {
            finish();
            return;
        }
        client = new SubsonicClient(server);
        album = new RemoteAlbum(getIntent().getStringExtra(EXTRA_ID),
                getIntent().getStringExtra(EXTRA_NAME),
                getIntent().getStringExtra(EXTRA_ARTIST),
                getIntent().getStringExtra(EXTRA_COVER));
        setContentView(R.layout.activity_remote_album);
        TextView title = (TextView) findViewById(R.id.album_title);
        TextView artist = (TextView) findViewById(R.id.album_artist);
        status = (TextView) findViewById(R.id.status);
        cover = (ImageView) findViewById(R.id.album_cover);
        title.setText(album.name.length() > 0 ? album.name : album.id);
        artist.setText(album.artist);
        loadCover();
        ListView list = (ListView) findViewById(R.id.list);
        adapter = new TrackAdapter(LayoutInflater.from(this));
        list.setAdapter(adapter);
        attachQueueMenu(list, adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                if (tracks.isEmpty()) return;
                Intent i = new Intent(RemoteAlbumActivity.this, PlayerService.class);
                i.setAction(PlayerService.ACTION_PLAY);
                i.putExtra(PlayerService.EXTRA_TRACKS, (java.io.Serializable) new ArrayList<Track>(tracks));
                i.putExtra(PlayerService.EXTRA_INDEX, position);
                startService(i);
                startActivity(new Intent(RemoteAlbumActivity.this, NowPlayingActivity.class));
            }
        });
        status.setText(R.string.loading);
        load();
    }

    private void loadCover() {
        final String url = album.coverId.length() > 0 ? client.coverUrl(album.coverId, 320) : null;
        if (url == null) {
            cover.setImageResource(R.drawable.ic_launcher);
            return;
        }
        Bitmap b = RemoteCovers.peek(url);
        if (b != null) {
            cover.setImageBitmap(b);
            return;
        }
        cover.setImageResource(R.drawable.ic_launcher);
        RemoteCovers.fetch(url, handler, new Runnable() {
            public void run() {
                if (isFinishing()) return;
                Bitmap loaded = RemoteCovers.peek(url);
                if (loaded != null) cover.setImageBitmap(loaded);
            }
        });
    }

    private void load() {
        Bg.run(new Runnable() {
            public void run() {
                ArrayList<Track> list = null;
                String error = null;
                try {
                    list = client.albumTracks(album);
                } catch (Exception e) {
                    error = e.getMessage();
                    if (error == null || error.length() == 0) error = e.getClass().getSimpleName();
                }
                final ArrayList<Track> listF = list;
                final String errorF = error;
                handler.post(new Runnable() {
                    public void run() {
                        onLoaded(listF, errorF);
                    }
                });
            }
        });
    }

    private void onLoaded(ArrayList<Track> list, String error) {
        if (isFinishing()) return;
        if (error != null) {
            status.setText(getString(R.string.load_failed, error));
            return;
        }
        tracks.clear();
        if (list != null) tracks.addAll(list);
        adapter.setTracks(tracks);
        if (tracks.isEmpty()) {
            status.setText(R.string.no_tracks);
        } else {
            status.setVisibility(View.GONE);
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        super.onCreateOptionsMenu(menu);
        menu.add(0, MENU_REFRESH, 0, getString(R.string.refresh));
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == MENU_REFRESH) {
            status.setText(R.string.loading);
            status.setVisibility(View.VISIBLE);
            load();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onResume() {
        super.onResume();
        svc = PlayerService.get();
    }
}
