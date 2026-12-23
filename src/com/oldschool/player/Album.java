package com.oldschool.player;

import java.util.ArrayList;

public class Album {
    public final String path;
    public final String name;
    public final ArrayList<Track> tracks = new ArrayList<Track>();
    public String coverPath;
    public String artist;
    public String title;
    public String year;

    public Album(String path, String name) {
        this.path = path;
        this.name = name;
        this.title = name;
    }
}
