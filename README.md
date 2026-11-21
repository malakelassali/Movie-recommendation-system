# Movie Recommendation System

A Java course project for recommending movies using MovieLens 100K ratings.

Team: Aya, Malak and Douae.

## Implemented so far

- Rating model and sparse rating data indexed by user and movie.
- Cosine and Pearson similarity calculations.
- Rating averages, a popularity baseline, and RMSE/precision-at-k metrics.
- User-based collaborative filtering with cosine or Pearson, including scoring evidence.
- Unit tests for ratings, similarity calculations, metrics and recommendations.

## User-based prediction evidence

`UserBasedRecommender.predictWithExplanation(userId, movieId)` returns a
`UserBasedPrediction`. `recommendWithExplanations(userId, candidates, limit)`
returns ranked predictions with the same evidence. Configure the engine with
either `CosineSimilarity` or `PearsonSimilarity`.

Each result identifies the user, movie and snapshot revision, and contains the
target user's training mean, the final score and the score before clamping.
Each selected neighbour contributes its user ID, overlap count, similarity,
candidate rating, full training mean and signed weighted deviation. Reconstruct
the unclamped score by adding the target mean to the sum of weighted deviations
divided by the sum of similarities. Keep negative and zero contributions when
checking the calculation; a UI can select positive contributions for supporting
reasons.

Fallback reasons distinguish empty training data, an unknown user, insufficient
history, no eligible neighbours and no eligible neighbours rating the candidate.
A fallback has no neighbour contributions or unclamped collaborative score.
Its final score comes from the popularity baseline, or is empty for empty
training data. Display text and catalogue lookups belong in application services.
The snapshot revision identifies the evidence's data version; services can
compare it with the current database revision to detect stale results.

## Run tests

Requires JDK 21 or newer. Maven is provided through the wrapper.

Windows:

```powershell
.\mvnw.cmd test
```

Linux/macOS:

```sh
./mvnw test
```

## Desktop application (C1)

Use a JDK 21 or newer installation and set JAVA_HOME to its directory.
JavaFX 21.0.2 and the JavaFX Maven plugin 0.0.8 are pinned in pom.xml.
Maven downloads the platform-specific JavaFX libraries on the first run.
No separate JavaFX SDK or database is needed for the sample catalogue.

Windows build and tests (give this command to A for Jenkins):

```powershell
.\mvnw.cmd clean verify
```

Windows launch:

```powershell
.\mvnw.cmd javafx:run
```

Linux/macOS: use ./mvnw clean verify and ./mvnw javafx:run.
A graphical desktop is required to launch the app. Jenkins can build and run
the ordinary unit tests without opening a window.

In IntelliJ, reload Maven after pulling pom.xml changes, select JDK 21 or newer
as the project SDK, and run the commands in the project-root terminal.

The Catalogue screen shows twelve sample movies using the existing Movie record.
Search by title, filter by genre, and use Previous/Next to navigate pages.
Profiles, Recommendations, Training and Evaluation currently provide navigation
destinations with placeholders. Their full workflows belong to later C tasks.

MovieApplication is the composition point: it creates the fake CatalogueService,
injects it into ShellController, loads shell.fxml, and applies application.css.
CatalogueService returns shared Movie records. When A's repository is ready,
replace FakeCatalogueService at this composition point with a service backed by
MovieRepository. The fake service's sample records are for UI development only.

Review pom.xml with the team before merging shared dependency changes.
Each teammate should launch through the wrapper and check all five navigation
buttons, title search (for example Toy), a genre filter, an empty search result,
and paging before marking the team acceptance check complete.
