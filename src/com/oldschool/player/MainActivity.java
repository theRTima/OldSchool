package com.oldschool.player;

import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.util.DisplayMetrics;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;

public class MainActivity extends PlayerActivity {
    private static final int MENU_VIEW = 1;
    private static final int MENU_NOW_PLAYING = 2;
    private static final int MENU_SETTINGS = 3;
    private static final int MENU_TRACKS = 4;
    private static final int MENU_SEARCH = 5;
    private static final int MENU_SERVERS = 6;

    private final ArrayList<Album> albums = new ArrayList<Album>();
    private final Handler handler = new Handler();
    private AlbumAdapter adapter;
    private GridAdapter gridAdapter;
    private ListView list;
    private GridView grid;
    private TextView empty;
    private LayoutInflater inflater;
    private int viewMode = -1;
    private int gridCols = -1;
    private ArrayList<Album> shown;
    private boolean loading;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        list = (ListView) findViewById(R.id.list);
        grid = (GridView) findViewById(R.id.grid);
        empty = (TextView) findViewById(R.id.empty);
        inflater = LayoutInflater.from(this);
        adapter = new AlbumAdapter();
        gridAdapter = new GridAdapter();
        list.setAdapter(adapter);
        grid.setAdapter(gridAdapter);
        AdapterView.OnItemClickListener click = new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                openAlbum(albums.get(position));
            }
        };
        list.setOnItemClickListener(click);
        grid.setOnItemClickListener(click);
        if (PlayerService.get() == null && Settings.hasSession(this)) {
            Intent i = new Intent(this, PlayerService.class);
            i.setAction(PlayerService.ACTION_RESTORE);
            startService(i);
        }
        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        svc = PlayerService.get();
        applyView();
        if (MusicLibrary.albumsCached() != shown) load();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(0, MENU_VIEW, 0, getString(Settings.view(this) == Settings.VIEW_GRID ? R.string.menu_list_view : R.string.menu_grid_view));
        menu.add(0, MENU_TRACKS, 1, getString(R.string.menu_all_tracks));
        menu.add(0, MENU_SEARCH, 2, getString(R.string.menu_search));
        menu.add(0, MENU_SERVERS, 3, getString(R.string.servers));
        menu.add(0, MENU_NOW_PLAYING, 4, getString(R.string.menu_now_playing));
        menu.add(0, MENU_SETTINGS, 5, getString(R.string.settings));
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == MENU_VIEW) {
            Settings.setView(this, Settings.view(this) == Settings.VIEW_GRID ? Settings.VIEW_LIST : Settings.VIEW_GRID);
            applyView();
            return true;
        }
        if (item.getItemId() == MENU_TRACKS) {
            startActivity(new Intent(this, TracksActivity.class));
            return true;
        }
        if (item.getItemId() == MENU_SEARCH) {
            startActivity(new Intent(this, SearchActivity.class));
            return true;
        }
        if (item.getItemId() == MENU_SERVERS) {
            startActivity(new Intent(this, ServersActivity.class));
            return true;
        }
        if (item.getItemId() == MENU_NOW_PLAYING) {
            startActivity(new Intent(this, NowPlayingActivity.class));
            return true;
        }
        if (item.getItemId() == MENU_SETTINGS) {
            startActivity(new Intent(this, SettingsActivity.class));
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void applyView() {
        int cols = Settings.gridCols(this);
        if (cols != gridCols) {
            gridCols = cols;
            grid.setNumColumns(cols);
            gridAdapter.notifyDataSetChanged();
        }
        int v = Settings.view(this);
        if (v == viewMode) return;
        viewMode = v;
        boolean g = v == Settings.VIEW_GRID;
        grid.setVisibility(g ? View.VISIBLE : View.GONE);
        list.setVisibility(g ? View.GONE : View.VISIBLE);
    }

    private int coverSize() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        int cols = Settings.gridCols(this);
        int spacing = (int) (2 * dm.density);
        int cell = (dm.widthPixels - spacing * (cols - 1)) / cols;
        int pad = (int) (4 * dm.density) * 2;
        return Math.max(cell - pad, 16);
    }

    private void openAlbum(Album a) {
        Intent i = new Intent(MainActivity.this, AlbumActivity.class);
        i.putExtra(AlbumActivity.EXTRA_ALBUM, a.path);
        startActivity(i);
    }

    private void load() {
        if (loading) return;
        ArrayList<Album> cachedAlbums = MusicLibrary.albumsCached();
        if (cachedAlbums != null) {
            show(cachedAlbums);
            return;
        }
        loading = true;
        Bg.run(new Runnable() {
            public void run() {
                final ArrayList<Album> found = MusicLibrary.albums(MainActivity.this);
                handler.post(new Runnable() {
                    public void run() {
                        loading = false;
                        show(found);
                    }
                });
            }
        });
    }

    private void show(ArrayList<Album> found) {
        shown = found;
        albums.clear();
        albums.addAll(found);
        adapter.notifyDataSetChanged();
        gridAdapter.notifyDataSetChanged();
        empty.setVisibility(albums.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void refresh() {
        adapter.notifyDataSetChanged();
        gridAdapter.notifyDataSetChanged();
    }

    private class AlbumAdapter extends BaseAdapter {
        public int getCount() { return albums.size(); }
        public Object getItem(int position) { return albums.get(position); }
        public long getItemId(int position) { return position; }

        public View getView(int position, View convertView, ViewGroup parent) {
            Holder h;
            if (convertView == null) {
                convertView = inflater.inflate(R.layout.row_album, parent, false);
                h = new Holder();
                h.cover = (ImageView) convertView.findViewById(R.id.cover);
                h.name = (TextView) convertView.findViewById(R.id.name);
                h.count = (TextView) convertView.findViewById(R.id.count);
                convertView.setTag(h);
            } else {
                h = (Holder) convertView.getTag();
            }
            final Album a = albums.get(position);
            h.name.setText(a.name);
            h.count.setText(getResources().getQuantityString(R.plurals.track_count, a.tracks.size(), a.tracks.size()));
            bindCover(a, h.cover);
            return convertView;
        }
    }

    private class GridAdapter extends BaseAdapter {
        public int getCount() { return albums.size(); }
        public Object getItem(int position) { return albums.get(position); }
        public long getItemId(int position) { return position; }

        public View getView(int position, View convertView, ViewGroup parent) {
            GridHolder h;
            if (convertView == null) {
                convertView = inflater.inflate(R.layout.grid_album, parent, false);
                h = new GridHolder();
                h.cover = (ImageView) convertView.findViewById(R.id.cover);
                h.name = (TextView) convertView.findViewById(R.id.name);
                convertView.setTag(h);
            } else {
                h = (GridHolder) convertView.getTag();
            }
            final Album a = albums.get(position);
            h.name.setText(a.name);
            int size = coverSize();
            ViewGroup.LayoutParams lp = h.cover.getLayoutParams();
            if (lp.height != size) {
                lp.height = size;
                h.cover.setLayoutParams(lp);
            }
            bindCover(a, h.cover);
            return convertView;
        }
    }

    private void bindCover(final Album a, ImageView cover) {
        Bitmap b = Covers.peek(a);
        if (b != null) {
            cover.setImageBitmap(b);
        } else {
            cover.setImageDrawable(null);
            Covers.fetch(a, handler, new Runnable() {
                public void run() {
                    refresh();
                }
            });
        }
    }

    private static class Holder {
        ImageView cover;
        TextView name;
        TextView count;
    }

    private static class GridHolder {
        ImageView cover;
        TextView name;
    }
}
