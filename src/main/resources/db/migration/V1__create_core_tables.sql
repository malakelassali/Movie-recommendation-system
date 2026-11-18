CREATE TABLE users (
                       user_id      INT          NOT NULL AUTO_INCREMENT,
                       display_name VARCHAR(100) NOT NULL,
                       PRIMARY KEY (user_id)
) ENGINE=InnoDB;

CREATE TABLE genres (
                        genre_id TINYINT     NOT NULL,
                        name     VARCHAR(50) NOT NULL,
                        PRIMARY KEY (genre_id),
                        UNIQUE KEY uq_genres_name (name)
) ENGINE=InnoDB;

CREATE TABLE movies (
                        movie_id      INT          NOT NULL,
                        title         VARCHAR(255) NOT NULL,
                        release_year  SMALLINT     NULL,
                        tmdb_id       INT          NULL,
                        PRIMARY KEY (movie_id),
                        KEY idx_movies_title (title)
) ENGINE=InnoDB;

CREATE TABLE movie_genres (
                              movie_id INT     NOT NULL,
                              genre_id TINYINT NOT NULL,
                              PRIMARY KEY (movie_id, genre_id),
                              KEY idx_movie_genres_genre (genre_id, movie_id),
                              CONSTRAINT fk_mg_movie FOREIGN KEY (movie_id) REFERENCES movies (movie_id),
                              CONSTRAINT fk_mg_genre FOREIGN KEY (genre_id) REFERENCES genres (genre_id)
) ENGINE=InnoDB;

CREATE TABLE ratings (
                         user_id  INT      NOT NULL,
                         movie_id INT      NOT NULL,
                         rating   TINYINT  NOT NULL,
                         rated_at DATETIME NOT NULL,
                         PRIMARY KEY (user_id, movie_id),
                         KEY idx_ratings_movie (movie_id, user_id),
                         CONSTRAINT chk_rating_range CHECK (rating BETWEEN 1 AND 5),
                         CONSTRAINT fk_r_user  FOREIGN KEY (user_id)  REFERENCES users (user_id),
                         CONSTRAINT fk_r_movie FOREIGN KEY (movie_id) REFERENCES movies (movie_id)
) ENGINE=InnoDB;

CREATE TABLE data_state (
                            id                    TINYINT NOT NULL,
                            ratings_revision      BIGINT  NOT NULL DEFAULT 0,
                            changes_since_cache   INT     NOT NULL DEFAULT 0,
                            PRIMARY KEY (id),
                            CONSTRAINT chk_single_row CHECK (id = 1)
) ENGINE=InnoDB;
INSERT INTO data_state (id) VALUES (1);

CREATE TABLE import_log (
                            import_id   BIGINT       NOT NULL AUTO_INCREMENT,
                            checksum    CHAR(64)     NOT NULL,
                            imported_at DATETIME     NOT NULL,
                            PRIMARY KEY (import_id),
                            UNIQUE KEY uq_import_checksum (checksum)
) ENGINE=InnoDB;
