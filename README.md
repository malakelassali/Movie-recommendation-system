# Movie Recommendation System

Our Java course project, built with JavaFX and MovieLens 100K ratings.

Team: Aya, Malak and Douae.

The app lets you browse movies, create a profile and rate what you have watched.
We use user-based filtering, item-based filtering and matrix factorization for
recommendations, with a popularity baseline for comparison.

Scores include explanations and mark fallbacks or older ratings. Use Training to
train matrix factorization in the background, then see its recommendations.

## Run the project

Use JDK 21 or newer and set `JAVA_HOME`.

```powershell
.\mvnw.cmd javafx:run
```

Set `TMDB_READ_TOKEN` to show movie posters. On Linux or macOS, use `./mvnw`.

For profiles that survive a restart, follow the [MySQL setup guide](importing-movielens.md).
Without database settings, the app runs a session-only demo.
The Training and Evaluation screens show progress and method comparisons.
For Windows launchers and packaging, see [the Windows guide](WINDOWS.md).

## Run tests

Run unit tests without Docker:

```powershell
.\mvnw.cmd test
```

For database integration tests, start Docker Desktop in Linux container mode and
wait until its engine is running. Testcontainers starts a temporary MySQL container
for the tests; you do not need to start the application's Compose database.

To run unit tests, database integration tests and the saved accuracy check together,
put the original `u1.base`, `u1.test` and `u.item` files in
`data/movielens/ml-100k`, then run:

```powershell
.\mvnw.cmd verify -Paccuracy '-Dapi.version=1.44'
```

The API setting works around Docker detection failures with Docker Engine 29 and
this project's Testcontainers version. On installations without that compatibility
issue, omit `'-Dapi.version=1.44'`. To skip the accuracy evaluation while keeping
unit and database tests, omit `-Paccuracy`.

## Compare the methods

Download [MovieLens 100K](https://grouplens.org/datasets/movielens/100k/) and put
`u1.base`, `u1.test` and `u.item` in `data/movielens/ml-100k`. From the project folder, run:

```powershell
.\mvnw.cmd compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java '-Dexec.mainClass=com.movierecommender.evaluation.EvaluationCli' '-Dexec.args=data/movielens/ml-100k target/evaluation 42'
```

Results are saved as JSON and CSV in `target/evaluation`. Keep the dataset files local.

Run `./mvnw test -Paccuracy` (`.\mvnw.cmd test -Paccuracy` on Windows) to check
accuracy against our saved results. See [the results and check details](evaluation/README.md).
