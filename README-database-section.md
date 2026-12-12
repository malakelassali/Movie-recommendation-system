## Database setup

You need JDK 21 and Docker.

1. Copy `env.example` to `.env` and choose values for `DB_PASSWORD` and `DB_ROOT_PASSWORD`.
2. Copy `db.properties.example` to `db.properties`. `db.user` and `db.password` must be the same as
   `DB_USER` and `DB_PASSWORD` in `.env`.
3. Start MySQL: `docker compose up -d`
4. Download [ml-100k](https://grouplens.org/datasets/movielens/100k/) and unzip it to `data/movielens/ml-100k/`.
5. Import the data (this also creates the tables):

```
./mvnw compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java "-Dexec.mainClass=com.movierecommender.data.MovieLensImportCommand" "-Dexec.args=data/movielens/ml-100k"
```

Running it a second time does nothing. To start from an empty database again:
`docker compose down -v`, then `docker compose up -d`, then run the import.

More details are in `docs/importing-movielens.md`.

## Tests

`./mvnw verify` runs all tests. The database tests start their own MySQL container with Testcontainers,
so Docker has to be running. They do not touch the database from `docker compose`.

If Docker answers "client version 1.32 is too old", create the file `.docker-java.properties` in your
home folder with the line `api.version=1.44`.
 