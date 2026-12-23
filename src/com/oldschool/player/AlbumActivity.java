package com.oldschool.player;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;

public class AlbumActivity extends PlayerActivity {
    public static final String EXTRA_ALBUM = "album";

    private final ArrayList<Track> tracks = new ArrayList<Track>();
    private Album album;
    private TrackAdapter adapter;
    private LayoutInflater inflater;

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
        inflater = LayoutInflater.from(this);
        tracks.addAll(album.tracks);
        ListView list = (ListView) findViewById(R.id.list);
        adapter = new TrackAdapter();
        list.setAdapter(adapter);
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

    private class TrackAdapter extends BaseAdapter {
        public int getCount() { return tracks.size(); }
        public Object getItem(int position) { return tracks.get(position); }
        public long getItemId(int position) { return position; }

        public View getView(int position, View convertView, ViewGroup parent) {
            ViewHolder h;
            if (convertView == null) {
                convertView = inflater.inflate(R.layout.row_track, parent, false);
                h = new ViewHolder();
                h.title = (TextView) convertView.findViewById(R.id.title);
                h.artist = (TextView) convertView.findViewById(R.id.artist);
                h.dur = (TextView) convertView.findViewById(R.id.dur);
                convertView.setTag(h);
            } else {
                h = (ViewHolder) convertView.getTag();
            }
            Track t = tracks.get(position);
            h.title.setText(t.name());
            h.artist.setText(t.artistName());
            if (h.dur != null) h.dur.setText(t.duration > 0 ? Track.time(t.duration) : "");
            return convertView;
        }
    }

    private static class ViewHolder {
        TextView title;
        TextView artist;
        TextView dur;
    }
}
