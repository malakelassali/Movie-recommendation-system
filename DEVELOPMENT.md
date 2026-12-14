# Development setup

Use JDK 21 or newer and set `JAVA_HOME`. Maven Wrapper provides Maven, and
`pom.xml` pins the JavaFX and test dependencies.

## Database

Follow [the MovieLens import guide](importing-movielens.md) to configure MySQL,
create the tables and import the dataset. Keep `.env` and `db.properties` local.
Without database settings, the desktop application uses a session-only demo.

## Build and run

On Windows:

```powershell
.\mvnw.cmd test
.\mvnw.cmd javafx:run
```

On Linux or macOS, use `./mvnw` instead of `.\mvnw.cmd`. Launching the application
requires a graphical desktop. In IntelliJ, reload the Maven project and select
JDK 21 or newer as the project SDK.

The application includes Discover, Profiles, For you, Training and Evaluation.
Discover supports title search, genre filters and pagination. MySQL mode uses
the imported catalogue and saves profiles and ratings across restarts.

## Database and accuracy checks

Start Docker Desktop in Linux container mode. With the MovieLens files in
`data/movielens/ml-100k`, run:

```powershell
.\mvnw.cmd verify -Paccuracy '-Dapi.version=1.44'
```

The database tests create temporary schemas in an isolated MySQL container.
They do not use the application's database. Omit `-Paccuracy` to skip the
MovieLens comparison. The API option supports newer Docker Engine versions.

## Jenkins

Start Jenkins with:

```powershell
docker compose -f docker-compose.jenkins.yml up -d --build
```

Open `http://localhost:8080`. Obtain the initial password from
`docker logs movierec-jenkins`, install the suggested plugins and create an admin
user. Create a Pipeline using the repository's `Jenkinsfile`. The pipeline runs
`./mvnw -B verify` and publishes unit and integration test results.

The Jenkins container uses the host's Docker socket to start the test database.
Jenkins data is stored in the `jenkins-home` volume. Stop Jenkins with
`docker compose -f docker-compose.jenkins.yml down`.

See [the Windows guide](WINDOWS.md) for packaging and installer checks.
