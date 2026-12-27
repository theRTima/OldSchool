package com.oldschool.player;

public class Server {
    public final String name;
    public final String url;
    public final String user;
    public final String password;

    public Server(String name, String url, String user, String password) {
        this.name = name != null ? name : "";
        this.url = url != null ? url : "";
        this.user = user != null ? user : "";
        this.password = password != null ? password : "";
    }
}
