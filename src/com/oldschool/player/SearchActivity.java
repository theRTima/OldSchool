package com.oldschool.player;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.ListView;

import java.util.ArrayList;

public class SearchActivity extends PlayerActivity {
    private final Handler handler = new Handler();
    private TrackAdapter adapter;
    private EditText query;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_search);
        query = (EditText) findViewById(R.id.query);
        ListView list = (ListView) findViewById(R.id.list);
        adapter = new TrackAdapter(LayoutInflater.from(this));
        list.setAdapter(adapter);
        attachQueueMenu(list, adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                Intent i = new Intent(SearchActivity.this, PlayerService.class);
                i.setAction(PlayerService.ACTION_PLAY);
                i.putExtra(PlayerService.EXTRA_QUERY, query.getText().toString());
                i.putExtra(PlayerService.EXTRA_INDEX, position);
                startService(i);
                startActivity(new Intent(SearchActivity.this, NowPlayingActivity.class));
            }
        });
        query.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            public void afterTextChanged(Editable s) {
                filter(s.toString());
            }
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        svc = PlayerService.get();
    }

    private void filter(final String q) {
        ArrayList<Track> lib = MusicLibrary.cached();
        if (lib == null) {
            Bg.run(new Runnable() {
                public void run() {
                    MusicLibrary.get(getApplicationContext());
                    handler.post(new Runnable() {
                        public void run() {
                            filter(q);
                        }
                    });
                }
            });
            return;
        }
        if (q == null || q.trim().length() == 0) {
            adapter.setTracks(new ArrayList<Track>());
            return;
        }
        adapter.setTracks(MusicLibrary.search(lib, q));
    }
}
