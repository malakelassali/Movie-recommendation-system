package com.movierecommender.data;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;

/** Applies the versioned SQL migrations in classpath:db/migration. Safe to run repeatedly. */
public final class DatabaseMigrator {

    private static final String LOCATION = "classpath:db/migration";

    private final String url;
    private final String user;
    private final String password;

    public DatabaseMigrator(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    public MigrateResult migrate() {
        return Flyway.configure()
                .dataSource(url, user, password)
                .locations(LOCATION)
                .connectRetries(10)
                .load()
                .migrate();
    }
}
