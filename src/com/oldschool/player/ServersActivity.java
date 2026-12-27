package com.oldschool.player;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;

public class ServersActivity extends PlayerActivity {
    private static final int CTX_REMOVE = 300;

    private final ArrayList<Server> servers = new ArrayList<Server>();
    private ListView list;
    private TextView empty;
    private Adapter adapter;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_servers);
        list = (ListView) findViewById(R.id.list);
        empty = (TextView) findViewById(R.id.empty);
        LayoutInflater li = LayoutInflater.from(this);
        adapter = new Adapter(li);
        list.setAdapter(adapter);
        Button add = (Button) findViewById(R.id.add_server);
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                startActivity(new Intent(ServersActivity.this, ServerFormActivity.class));
            }
        });
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                Intent i = new Intent(ServersActivity.this, RemoteAlbumsActivity.class);
                i.putExtra(RemoteAlbumsActivity.EXTRA_SERVER, servers.get(position).url);
                startActivity(i);
            }
        });
        list.setOnCreateContextMenuListener(new View.OnCreateContextMenuListener() {
            public void onCreateContextMenu(android.view.ContextMenu menu, View v,
                                            android.view.ContextMenu.ContextMenuInfo menuInfo) {
                menu.add(0, CTX_REMOVE, 0, getString(R.string.remove_server));
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        svc = PlayerService.get();
        reload();
    }

    private void reload() {
        servers.clear();
        servers.addAll(Servers.all(this));
        adapter.notifyDataSetChanged();
        empty.setVisibility(servers.isEmpty() ? View.VISIBLE : View.GONE);
    }

    @Override
    public boolean onContextItemSelected(MenuItem item) {
        if (item.getItemId() != CTX_REMOVE) return super.onContextItemSelected(item);
        AdapterView.AdapterContextMenuInfo info = (AdapterView.AdapterContextMenuInfo) item.getMenuInfo();
        if (info == null || info.position < 0 || info.position >= servers.size()) return true;
        final Server s = servers.get(info.position);
        new AlertDialog.Builder(this)
                .setMessage(R.string.remove_server_confirm)
                .setPositiveButton(R.string.remove, new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int which) {
                        Servers.remove(ServersActivity.this, s.url);
                        reload();
                        Toast.makeText(ServersActivity.this, R.string.server_removed, Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
        return true;
    }

    private class Adapter extends BaseAdapter {
        private final LayoutInflater li;

        Adapter(LayoutInflater li) {
            this.li = li;
        }

        public int getCount() { return servers.size(); }
        public Object getItem(int position) { return servers.get(position); }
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
            Server s = servers.get(position);
            h.cover.setVisibility(View.GONE);
            h.name.setText(s.name.length() > 0 ? s.name : s.url);
            h.count.setText(s.url);
            return convertView;
        }
    }

    private static class Holder {
        ImageView cover;
        TextView name;
        TextView count;
    }
}
