package com.oldschool.player;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;

public class TracksActivity extends PlayerActivity {
    private static final int[] SORT_NAMES = {R.string.sort_title, R.string.sort_artist, R.string.sort_album, R.string.sort_length};

    private final ArrayList<Track> tracks = new ArrayList<Track>();
    private final Handler handler = new Handler();
    private TrackAdapter adapter;
    private LayoutInflater inflater;
    private TextView header;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_album);
        header = (TextView) findViewById(R.id.album_name);
        inflater = LayoutInflater.from(this);
        ListView list = (ListView) findViewById(R.id.list);
        adapter = new TrackAdapter();
        list.setAdapter(adapter);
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
        tracks.clear();
        tracks.addAll(MusicLibrary.sortedBy(lib, Settings.trackSort(this)));
        adapter.notifyDataSetChanged();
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
            if (h.dur != null) {
                h.dur.setText(t.duration > 0 ? Track.time(t.duration) : "");
            }
            return convertView;
        }
    }

    private static class ViewHolder {
        TextView title;
        TextView artist;
        TextView dur;
    }
}
