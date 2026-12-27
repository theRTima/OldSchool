package com.oldschool.player;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;

public class RemoteAlbumsActivity extends PlayerActivity {
    public static final String EXTRA_SERVER = "server";

    private static final int PAGE = 200;
    private static final int MENU_REFRESH = 110;

    private final Handler handler = new Handler();
    private final ArrayList<RemoteAlbum> albums = new ArrayList<RemoteAlbum>();
    private Server server;
    private SubsonicClient client;
    private ListView list;
    private TextView empty;
    private Adapter adapter;
    private boolean loading;
    private boolean done;
    private int offset;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String url = getIntent().getStringExtra(EXTRA_SERVER);
        server = Servers.find(this, url);
        if (server == null) {
            finish();
            return;
        }
        client = new SubsonicClient(server);
        setContentView(R.layout.activity_remote_albums);
        TextView header = (TextView) findViewById(R.id.header);
        header.setText(server.name.length() > 0 ? server.name : server.url);
        list = (ListView) findViewById(R.id.list);
        empty = (TextView) findViewById(R.id.empty);
        adapter = new Adapter(LayoutInflater.from(this));
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                RemoteAlbum a = albums.get(position);
                Intent i = new Intent(RemoteAlbumsActivity.this, RemoteAlbumActivity.class);
                i.putExtra(RemoteAlbumActivity.EXTRA_SERVER, server.url);
                i.putExtra(RemoteAlbumActivity.EXTRA_ID, a.id);
                i.putExtra(RemoteAlbumActivity.EXTRA_NAME, a.name);
                i.putExtra(RemoteAlbumActivity.EXTRA_ARTIST, a.artist);
                i.putExtra(RemoteAlbumActivity.EXTRA_COVER, a.coverId);
                startActivity(i);
            }
        });
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            public void onScrollStateChanged(AbsListView view, int scrollState) {
            }

            public void onScroll(AbsListView view, int first, int visible, int total) {
                if (total > 0 && first + visible >= total - 5 && !done && !loading) load();
            }
        });
        load();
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
            if (loading) return true;
            albums.clear();
            offset = 0;
            done = false;
            adapter.notifyDataSetChanged();
            empty.setText(R.string.loading);
            empty.setVisibility(View.VISIBLE);
            list.setSelection(0);
            load();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void load() {
        if (loading || done) return;
        loading = true;
        if (albums.isEmpty()) {
            empty.setText(R.string.loading);
            empty.setVisibility(View.VISIBLE);
        }
        final int off = offset;
        Bg.run(new Runnable() {
            public void run() {
                ArrayList<RemoteAlbum> page = null;
                String error = null;
                try {
                    page = client.albums(off, PAGE);
                } catch (Exception e) {
                    error = e.getMessage();
                    if (error == null || error.length() == 0) error = e.getClass().getSimpleName();
                }
                final ArrayList<RemoteAlbum> pageF = page;
                final String errorF = error;
                handler.post(new Runnable() {
                    public void run() {
                        onLoaded(pageF, errorF);
                    }
                });
            }
        });
    }

    private void onLoaded(ArrayList<RemoteAlbum> page, String error) {
        loading = false;
        if (isFinishing()) return;
        if (error != null) {
            done = true;
            String msg = getString(R.string.load_failed, error);
            if (albums.isEmpty()) {
                empty.setText(msg);
                empty.setVisibility(View.VISIBLE);
            } else {
                Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (page != null) {
            albums.addAll(page);
            offset += page.size();
            if (page.size() < PAGE) done = true;
        } else {
            done = true;
        }
        adapter.notifyDataSetChanged();
        if (albums.isEmpty()) {
            empty.setText(done ? R.string.no_albums : R.string.loading);
            empty.setVisibility(View.VISIBLE);
        } else {
            empty.setVisibility(View.GONE);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        svc = PlayerService.get();
    }

    private void refresh() {
        adapter.notifyDataSetChanged();
    }

    private class Adapter extends BaseAdapter {
        private final LayoutInflater li;

        Adapter(LayoutInflater li) {
            this.li = li;
        }

        public int getCount() { return albums.size(); }
        public Object getItem(int position) { return albums.get(position); }
        public long getItemId(int position) { return position; }

        public View getView(int position, View convertView, ViewGroup parent) {
            Holder h;
            if (convertView == null) {
                convertView = li.inflate(R.layout.row_album, parent, false);
                h = new Holder();
                h.cover = (ImageView) convertView.findViewById(R.id.cover);
                h.name = (TextView) convertView.findViewById(R.id.name);
                h.count = (TextView) convertView.findViewById(R.id.count);
                convertView.setTag(h);
            } else {
                h = (Holder) convertView.getTag();
            }
            final RemoteAlbum a = albums.get(position);
            h.name.setText(a.name.length() > 0 ? a.name : a.id);
            h.count.setText(a.artist);
            final String coverUrl = a.coverId.length() > 0 ? client.coverUrl(a.coverId, 256) : null;
            if (coverUrl == null) {
                h.cover.setImageDrawable(null);
            } else {
                Bitmap b = RemoteCovers.peek(coverUrl);
                if (b != null) {
                    h.cover.setImageBitmap(b);
                } else {
                    h.cover.setImageDrawable(null);
                    RemoteCovers.fetch(coverUrl, handler, new Runnable() {
                        public void run() {
                            refresh();
                        }
                    });
                }
            }
            return convertView;
        }
    }

    private static class Holder {
        ImageView cover;
        TextView name;
        TextView count;
    }
}
