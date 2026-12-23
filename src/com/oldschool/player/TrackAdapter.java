package com.oldschool.player;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import java.util.ArrayList;

public class TrackAdapter extends BaseAdapter {
    private final LayoutInflater inflater;
    private final ArrayList<Track> tracks = new ArrayList<Track>();

    public TrackAdapter(LayoutInflater inflater) {
        this.inflater = inflater;
    }

    public void setTracks(ArrayList<? extends Track> list) {
        tracks.clear();
        tracks.addAll(list);
        notifyDataSetChanged();
    }

    public int getCount() { return tracks.size(); }
    public Object getItem(int position) { return tracks.get(position); }
    public long getItemId(int position) { return position; }

    public Track getTrack(int position) {
        return (position >= 0 && position < tracks.size()) ? tracks.get(position) : null;
    }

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
        h.dur.setText(t.duration > 0 ? Track.time(t.duration) : "");
        return convertView;
    }

    private static class ViewHolder {
        TextView title;
        TextView artist;
        TextView dur;
    }
}
