package com.movierecommender.ui;

import com.movierecommender.dao.DbConfig;

import java.nio.file.Files;
import java.nio.file.Path;

public final class WindowsLauncher {
    private WindowsLauncher() {}

    public static void main(String[] args) {
        String localAppData = System.getenv("LOCALAPPDATA");
        if (System.getProperty(DbConfig.PATH_PROPERTY) == null && localAppData != null) {
            var config = Path.of(localAppData, "MovieRoom", DbConfig.DEFAULT_FILE);
            if (Files.exists(config)) {
                System.setProperty(DbConfig.PATH_PROPERTY, config.toString());
            }
        }
        MovieApplication.main(args);
    }
}
