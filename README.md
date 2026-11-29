# Movie Recommendation System

A Java course project for recommending movies using MovieLens 100K ratings.

Team: Aya, Malak and Douae.

## Implemented so far

- Rating model and sparse rating data indexed by user and movie.
- Cosine and Pearson similarity calculations.
- Rating averages, a popularity baseline, and RMSE/precision-at-k metrics.
- User-based collaborative filtering with cosine or Pearson, including scoring evidence.
- Item-based collaborative filtering with cosine or Pearson, including scoring evidence
  and versioned neighbour pools for cache persistence.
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

## Item-based recommendations (B5)

`ItemBasedRecommender` compares movies through their common raters. Both metrics
use the existing `Similarity` strategies. Pearson centres each movie's ratings
over the overlap when calculating similarity. Prediction uses full training
movie means:

```text
prediction(u, i) = mean(i)
    + sum(similarity(i, j) * (rating(u, j) - mean(j))) / sum(similarity(i, j))
```

Only finite, positive similarities with at least `minOverlap` common raters
qualify. The candidate cannot be its own neighbour. Each candidate has a pool
of up to `neighbourPoolSize` movies ordered by descending similarity, then
ascending movie ID. Scoring selects up to `maxNeighbours` movies from that pool
that the user has rated. `maxNeighbours` must fit within the pool size.
The overlap threshold counts common raters, not the active user's history;
one rated movie can support a prediction.

The pool is selected before checking the user's ratings. A small pool can
therefore have no usable support even if a similar movie outside it was rated.
Use a larger pool when more coverage is needed. Direct and cached scoring
apply this same policy. Recommendations exclude movies rated in the training
snapshot, deduplicate candidates, and break equal scores by movie ID.
Application services must also exclude any ratings saved after that snapshot.

```java
var config= new ItemSimilarityConfig(ItemSimilarityConfig.Metric.PEARSON, 100, 2);
var direct= new ItemBasedRecommender(snapshot, config, 20, 2);
var prediction= direct.predictWithExplanation(userId, movieId);
var recommendations= direct.recommendWithExplanations(userId, catalogueIds, 10);

var cache= new ItemSimilarityBuilder(snapshot, config).build();
var cached= new ItemBasedRecommender(snapshot, cache, 20, 2);
```

Choose `ItemSimilarityConfig.Metric.COSINE` for the cosine variant.
`ItemBasedPrediction` includes the user, candidate, snapshot revision, candidate
mean, final score, unclamped score, and the actual contributing movie ratings.
Each contribution contains its movie ID, overlap, similarity, user's rating,
full training movie mean, and signed weighted deviation. Keep zero and negative
deviations when reconstructing the score; display text and title lookups belong
in application services. Final scores are clamped to 1 through 5.

Fallbacks distinguish empty training data, an unknown user, an unknown movie,
no eligible neighbours, and no rated support within the pool. They use the
same smoothed `PopularityBaseline` as user-based filtering and carry no
collaborative contributions or unclamped score. Empty training data has no score.

### Neighbour handoff to A

`ItemSimilarityBuilder` and `ItemSimilarityCache` implement `ItemNeighbourSource`,
so the same engine scores directly calculated and cached pools. The builder
compares each movie pair once when building a full version and keeps bounded
top pools. There is no JDBC or JavaFX dependency in this path.

Persist `cache.rows()` as directed `ItemNeighbour` records: `movieId`,
`neighbourId`, `similarity`, and `overlap`. The version metadata is
`cache.snapshotRevision()`, `cache.config().metric().name()`, and
`cache.config().fingerprint()`. The SHA-256 fingerprint includes the metric,
pool size, minimum overlap, positive-neighbour policy, and scoring version.
The scoring limit and fallback smoothing do not change the cached rows.
Keep the full configuration with the version so it can be reconstructed.

Load a complete version matching the requested configuration fingerprint, then
restore it with `new ItemSimilarityCache(revision, config, rows)`. Restoration
copies and sorts the rows and rejects duplicates, invalid overlap, and oversized
pools. The engine rejects a neighbour source from a different snapshot revision.
Revision IDs must identify the same training data; do not reuse them for different
evaluation splits. A owns SQL, refresh scheduling, and atomic version activation.

Evaluation should construct a fresh builder from the experiment's training-only
snapshot, bypassing the live database cache. Held-out ratings must not contribute
to similarities, means, or neighbour selection.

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
