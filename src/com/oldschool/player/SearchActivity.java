package com.oldschool.player;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.ContextMenu;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;

public class SearchActivity extends PlayerActivity {
    private static final int CTX_PLAY_NEXT = 200;
    private static final int CTX_QUEUE = 201;

    private static final ExecutorService SEARCH = Executors.newSingleThreadExecutor(new ThreadFactory() {
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "search");
            t.setDaemon(true);
            return t;
        }
    });

    private final Handler handler = new Handler();
    private final ArrayList<Track> local = new ArrayList<Track>();
    private final ArrayList<Group> remote = new ArrayList<Group>();
    private final ArrayList<Row> rows = new ArrayList<Row>();
    private EditText query;
    private RowAdapter adapter;
    private volatile int gen;
    private String activeQuery = "";

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_search);
        query = (EditText) findViewById(R.id.query);
        ListView list = (ListView) findViewById(R.id.list);
        adapter = new RowAdapter(LayoutInflater.from(this));
        list.setAdapter(adapter);
        list.setOnCreateContextMenuListener(new View.OnCreateContextMenuListener() {
            public void onCreateContextMenu(ContextMenu menu, View v, ContextMenu.ContextMenuInfo menuInfo) {
                menu.add(0, CTX_PLAY_NEXT, 0, getString(R.string.play_next));
                menu.add(0, CTX_QUEUE, 1, getString(R.string.add_to_queue));
            }
        });
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                openRow(position);
            }
        });
        query.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            public void afterTextChanged(Editable s) {
                onQuery(s.toString());
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        svc = PlayerService.get();
        if (query != null && query.getText().length() > 0) onQuery(query.getText().toString());
    }

    @Override
    protected void onDestroy() {
        gen++;
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private void onQuery(String text) {
        final String q = text.trim();
        activeQuery = q;
        final int my = ++gen;
        local.clear();
        remote.clear();
        handler.removeCallbacksAndMessages(null);
        if (q.length() == 0) {
            render();
            return;
        }
        ArrayList<Track> lib = MusicLibrary.cached();
        if (lib == null) {
            Bg.run(new Runnable() {
                public void run() {
                    MusicLibrary.get(getApplicationContext());
                    ArrayList<Track> found = MusicLibrary.search(MusicLibrary.cached(), q);
                    final ArrayList<Track> foundF = found;
                    handler.post(new Runnable() {
                        public void run() {
                            if (my != gen) return;
                            local.clear();
                            local.addAll(foundF);
                            render();
                        }
                    });
                }
            });
        } else {
            local.addAll(MusicLibrary.search(lib, q));
            render();
        }
        handler.postDelayed(new Runnable() {
            public void run() {
                if (my != gen) return;
                searchServers(q, my);
            }
        }, 500);
    }

    private void searchServers(final String q, final int my) {
        final ArrayList<Server> servers = Servers.all(this);
        if (servers.isEmpty()) return;
        SEARCH.execute(new Runnable() {
            public void run() {
                final ArrayList<Group> groups = new ArrayList<Group>();
                for (int i = 0; i < servers.size(); i++) {
                    if (my != gen) return;
                    Server s = servers.get(i);
                    try {
                        ArrayList<Track> songs = new SubsonicClient(s).search(q);
                        if (songs.size() > 0) {
                            groups.add(new Group(s.name.length() > 0 ? s.name : s.url, songs));
                        }
                    } catch (Exception e) {
                    }
                }
                handler.post(new Runnable() {
                    public void run() {
                        if (my != gen) return;
                        remote.clear();
                        remote.addAll(groups);
                        render();
                    }
                });
            }
        });
    }

    private void render() {
        rows.clear();
        boolean hasRemote = !remote.isEmpty();
        if (!local.isEmpty()) {
            if (hasRemote) rows.add(Row.header(getString(R.string.library)));
            for (int i = 0; i < local.size(); i++) rows.add(Row.track(local.get(i), null, i));
        }
        for (int g = 0; g < remote.size(); g++) {
            Group group = remote.get(g);
            rows.add(Row.header(group.name));
            for (int i = 0; i < group.tracks.size(); i++) {
                rows.add(Row.track(group.tracks.get(i), group.tracks, i));
            }
        }
        adapter.notifyDataSetChanged();
    }

    private void openRow(int position) {
        Row r = adapter.getRow(position);
        if (r == null || r.track == null) return;
        Intent i = new Intent(this, PlayerService.class);
        i.setAction(PlayerService.ACTION_PLAY);
        if (r.group == null) {
            i.putExtra(PlayerService.EXTRA_QUERY, activeQuery);
            i.putExtra(PlayerService.EXTRA_INDEX, r.index);
        } else {
            i.putExtra(PlayerService.EXTRA_TRACKS, (java.io.Serializable) new ArrayList<Track>(r.group));
            i.putExtra(PlayerService.EXTRA_INDEX, r.index);
        }
        startService(i);
        startActivity(new Intent(this, NowPlayingActivity.class));
    }

    @Override
    public boolean onContextItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id != CTX_PLAY_NEXT && id != CTX_QUEUE) return super.onContextItemSelected(item);
        AdapterView.AdapterContextMenuInfo info = (AdapterView.AdapterContextMenuInfo) item.getMenuInfo();
        Row r = info != null ? adapter.getRow(info.position) : null;
        Track t = r != null ? r.track : null;
        if (t == null) return true;
        Intent i = new Intent(this, PlayerService.class);
        i.setAction(PlayerService.ACTION_ENQUEUE);
        i.putExtra(PlayerService.EXTRA_TRACKS, (java.io.Serializable) t);
        i.putExtra(PlayerService.EXTRA_NEXT, id == CTX_PLAY_NEXT);
        startService(i);
        Toast.makeText(this, id == CTX_PLAY_NEXT ? R.string.queued_next : R.string.queued_end, Toast.LENGTH_SHORT).show();
        return true;
    }

    private static final class Group {
        final String name;
        final ArrayList<Track> tracks;

        Group(String name, ArrayList<Track> tracks) {
            this.name = name;
            this.tracks = tracks;
        }
    }

    private static final class Row {
        final String header;
        final Track track;
        final ArrayList<Track> group;
        final int index;

        private Row(String header, Track track, ArrayList<Track> group, int index) {
            this.header = header;
            this.track = track;
            this.group = group;
            this.index = index;
        }

        static Row header(String label) {
            return new Row(label, null, null, -1);
        }

        static Row track(Track t, ArrayList<Track> group, int index) {
            return new Row(null, t, group, index);
        }
    }

    private class RowAdapter extends BaseAdapter {
        private final LayoutInflater li;

        RowAdapter(LayoutInflater li) {
            this.li = li;
        }

        public int getCount() { return rows.size(); }
        public Object getItem(int position) { return rows.get(position); }
        public long getItemId(int position) { return position; }

        @Override
        public int getViewTypeCount() { return 2; }

        @Override
        public int getItemViewType(int position) { return rows.get(position).track == null ? 0 : 1; }

        public Row getRow(int position) {
            return (position >= 0 && position < rows.size()) ? rows.get(position) : null;
        }

        public View getView(int position, View convertView, ViewGroup parent) {
            Row r = rows.get(position);
            if (r.track == null) {
                TextView tv;
                if (convertView == null || !(convertView instanceof TextView)) {
                    tv = (TextView) li.inflate(R.layout.row_header, parent, false);
                } else {
                    tv = (TextView) convertView;
                }
                tv.setText(r.header);
                return tv;
            }
            Holder h;
            if (convertView == null || !(convertView.getTag() instanceof Holder)) {
                convertView = li.inflate(R.layout.row_track, parent, false);
                h = new Holder();
                h.title = (TextView) convertView.findViewById(R.id.title);
                h.artist = (TextView) convertView.findViewById(R.id.artist);
                h.dur = (TextView) convertView.findViewById(R.id.dur);
                convertView.setTag(h);
            } else {
                h = (Holder) convertView.getTag();
            }
            Track t = r.track;
            h.title.setText(t.name());
            h.artist.setText(t.artistName());
            h.dur.setText(t.duration > 0 ? Track.time(t.duration) : "");
            return convertView;
        }
    }

    private static class Holder {
        TextView title;
        TextView artist;
        TextView dur;
    }
}
