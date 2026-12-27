package com.oldschool.player;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.view.ContextMenu;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;

public class RemoteAlbumActivity extends PlayerActivity {
    public static final String EXTRA_SERVER = "server";
    public static final String EXTRA_ID = "id";
    public static final String EXTRA_NAME = "name";
    public static final String EXTRA_ARTIST = "artist";
    public static final String EXTRA_COVER = "cover";

    private static final int MENU_REFRESH = 110;
    private static final int MENU_DOWNLOAD_ALBUM = 111;
    private static final int CTX_PLAY_NEXT = 200;
    private static final int CTX_QUEUE = 201;
    private static final int CTX_DOWNLOAD = 202;
    private static final int CTX_DOWNLOADED = 203;

    private final Handler handler = new Handler();
    private final ArrayList<Track> tracks = new ArrayList<Track>();
    private Server server;
    private SubsonicClient client;
    private RemoteAlbum album;
    private TextView status;
    private ImageView cover;
    private TrackAdapter adapter;
    private boolean loaded;

    private final Downloads.Listener downloadListener = new Downloads.Listener() {
        public void onDownloadEvent() {
            refreshDownloadStatus();
        }
    };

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
        list.setOnCreateContextMenuListener(new View.OnCreateContextMenuListener() {
            public void onCreateContextMenu(ContextMenu menu, View v, ContextMenu.ContextMenuInfo menuInfo) {
                AdapterView.AdapterContextMenuInfo info = (AdapterView.AdapterContextMenuInfo) menuInfo;
                Track t = info != null ? adapter.getTrack(info.position) : null;
                menu.add(0, CTX_PLAY_NEXT, 0, getString(R.string.play_next));
                menu.add(0, CTX_QUEUE, 1, getString(R.string.add_to_queue));
                if (t != null) {
                    if (Downloads.isDownloaded(album, t)) {
                        menu.add(0, CTX_DOWNLOADED, 2, getString(R.string.downloaded)).setEnabled(false);
                    } else {
                        menu.add(0, CTX_DOWNLOAD, 2, getString(R.string.download_track));
                    }
                }
            }
        });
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

    @Override
    public boolean onContextItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id != CTX_PLAY_NEXT && id != CTX_QUEUE && id != CTX_DOWNLOAD) {
            if (id == CTX_DOWNLOADED) return true;
            return super.onContextItemSelected(item);
        }
        AdapterView.AdapterContextMenuInfo info = (AdapterView.AdapterContextMenuInfo) item.getMenuInfo();
        final Track t = info != null ? adapter.getTrack(info.position) : null;
        if (t == null) return true;
        if (id == CTX_DOWNLOAD) {
            new AlertDialog.Builder(this)
                    .setMessage(R.string.download_track_confirm)
                    .setPositiveButton(R.string.download, new DialogInterface.OnClickListener() {
                        public void onClick(DialogInterface d, int which) {
                            Downloads.downloadTrack(RemoteAlbumActivity.this, server, album, t);
                        }
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
            return true;
        }
        Intent i = new Intent(this, PlayerService.class);
        i.setAction(PlayerService.ACTION_ENQUEUE);
        i.putExtra(PlayerService.EXTRA_PATH, t.path);
        i.putExtra(PlayerService.EXTRA_NEXT, id == CTX_PLAY_NEXT);
        startService(i);
        Toast.makeText(this, id == CTX_PLAY_NEXT ? R.string.queued_next : R.string.queued_end, Toast.LENGTH_SHORT).show();
        return true;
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
            status.setVisibility(View.VISIBLE);
            return;
        }
        loaded = true;
        tracks.clear();
        if (list != null) tracks.addAll(list);
        adapter.setTracks(tracks);
        if (tracks.isEmpty()) {
            status.setText(R.string.no_tracks);
            status.setVisibility(View.VISIBLE);
        } else {
            refreshDownloadStatus();
        }
    }

    private void refreshDownloadStatus() {
        if (status == null) return;
        String s = Downloads.status();
        if (s == null) s = "";
        if (s.length() > 0) {
            status.setText(s);
            status.setVisibility(View.VISIBLE);
        } else if (loaded && !tracks.isEmpty()) {
            status.setVisibility(View.GONE);
        }
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        super.onCreateOptionsMenu(menu);
        menu.add(0, MENU_REFRESH, 0, getString(R.string.refresh));
        menu.add(0, MENU_DOWNLOAD_ALBUM, 1, getString(R.string.download_album));
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == MENU_REFRESH) {
            loaded = false;
            status.setText(R.string.loading);
            status.setVisibility(View.VISIBLE);
            load();
            return true;
        }
        if (item.getItemId() == MENU_DOWNLOAD_ALBUM) {
            if (tracks.isEmpty()) {
                Toast.makeText(this, R.string.no_tracks, Toast.LENGTH_SHORT).show();
            } else {
                Downloads.downloadAlbum(this, server, album, new ArrayList<Track>(tracks));
            }
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onResume() {
        super.onResume();
        svc = PlayerService.get();
        Downloads.setListener(downloadListener);
        refreshDownloadStatus();
    }

    @Override
    protected void onPause() {
        super.onPause();
        Downloads.setListener(null);
    }
}
