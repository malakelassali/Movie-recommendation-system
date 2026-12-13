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

On Windows use `.\mvnw.cmd` instead of `./mvnw`.

Running the import a second time does nothing. To start from an empty database again:
`docker compose down -v`, then `docker compose up -d`, then run the import.

More details are in `docs/importing-movielens.md`.

## Run tests

Requires JDK 21 or newer. Maven is provided through the wrapper.

Unit tests only (no Docker needed):

Windows:

```
.\mvnw.cmd test
```

Linux/macOS:

```
./mvnw test
```

All tests, including the database tests: `./mvnw verify` (Windows: `.\mvnw.cmd verify`). The database tests
start their own MySQL container with Testcontainers, so Docker has to be running. They do not touch the
database from `docker compose`.

If Docker answers "client version 1.32 is too old", create the file `.docker-java.properties` in your
home folder with the line `api.version=1.44`.

## Desktop application (C1)

Use a JDK 21 or newer installation and set JAVA_HOME to its directory. JavaFX 21.0.2 and the JavaFX Maven plugin 0.0.8 are pinned in pom.xml. Maven downloads the platform-specific JavaFX libraries on the first run. No separate JavaFX SDK or database is needed for the sample catalogue.

Windows build and tests (give this command to A for Jenkins):

```
.\mvnw.cmd clean verify
```

Windows launch:

```
.\mvnw.cmd javafx:run
```

Linux/macOS: use `./mvnw clean verify` and `./mvnw javafx:run`. A graphical desktop is required to launch the app. Jenkins can build and run the ordinary unit tests without opening a window.

In IntelliJ, reload Maven after pulling pom.xml changes, select JDK 21 or newer as the project SDK, and run the commands in the project-root terminal.

The Catalogue screen shows twelve sample movies using the existing Movie record. Search by title, filter by genre, and use Previous/Next to navigate pages. Profiles, Recommendations, Training and Evaluation currently provide navigation destinations with placeholders. Their full workflows belong to later C tasks.

MovieApplication is the composition point: it creates the fake CatalogueService, injects it into ShellController, loads shell.fxml, and applies application.css. CatalogueService returns shared Movie records. When A's repository is ready, replace FakeCatalogueService at this composition point with a service backed by MovieRepository. The fake service's sample records are for UI development only.

Review pom.xml with the team before merging shared dependency changes. Each teammate should launch through the wrapper and check all five navigation buttons, title search (for example Toy), a genre filter, an empty search result, and paging before marking the team acceptance check complete.

## Jenkins

Start it with one command:

```
docker compose -f docker-compose.jenkins.yml up -d --build
```

1. Open http://localhost:8080. The first password is printed by `docker logs movierec-jenkins`.
2. Install the suggested plugins and create an admin user.
3. New Item, type Pipeline, and under Pipeline choose "Pipeline script from SCM". Enter the repository
   URL and the branch. Jenkins then uses the `Jenkinsfile` in the repository.
4. Build Now. The build runs `./mvnw verify`. The tests start their own MySQL container through the
   Docker socket that is mounted into the Jenkins container.

Jenkins keeps its data in the `jenkins-home` volume. To stop it: `docker compose -f docker-compose.jenkins.yml down`
(add `-v` to also delete its data).