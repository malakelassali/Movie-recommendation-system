CREATE TABLE similarity_cache_versions (
                                           version_id           BIGINT      NOT NULL AUTO_INCREMENT,
                                           metric               VARCHAR(20) NOT NULL,
                                           config_fingerprint   VARCHAR(64) NOT NULL,
                                           snapshot_revision    BIGINT      NOT NULL,
                                           active               BOOLEAN     NOT NULL DEFAULT FALSE,
                                           created_at           DATETIME    NOT NULL,
                                           PRIMARY KEY (version_id),
                                           KEY idx_cache_active (metric, active)
) ENGINE=InnoDB;

CREATE TABLE item_similarities (
                                   version_id   BIGINT NOT NULL,
                                   movie_id     INT    NOT NULL,
                                   neighbour_id INT    NOT NULL,
                                   similarity   DOUBLE NOT NULL,
                                   overlap      INT    NOT NULL,
                                   PRIMARY KEY (version_id, movie_id, neighbour_id),
                                   CONSTRAINT fk_is_version FOREIGN KEY (version_id) REFERENCES similarity_cache_versions (version_id),
                                   CONSTRAINT fk_is_movie   FOREIGN KEY (movie_id)   REFERENCES movies (movie_id),
                                   CONSTRAINT fk_is_neigh   FOREIGN KEY (neighbour_id) REFERENCES movies (movie_id)
) ENGINE=InnoDB;
