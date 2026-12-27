package com.oldschool.player;

public class RemoteAlbum {
    public final String id;
    public final String name;
    public final String artist;
    public final String coverId;

    public RemoteAlbum(String id, String name, String artist, String coverId) {
        this.id = id != null ? id : "";
        this.name = name != null ? name : "";
        this.artist = artist != null ? artist : "";
        this.coverId = coverId != null ? coverId : "";
    }
}
