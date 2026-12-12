ALTER TABLE movies
    ADD COLUMN poster_url VARCHAR(512) NULL AFTER tmdb_id,
    ADD CONSTRAINT chk_movies_tmdb_id CHECK (tmdb_id IS NULL OR tmdb_id > 0);
