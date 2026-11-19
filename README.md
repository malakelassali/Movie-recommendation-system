# Movie Recommendation System

A Java course project for recommending movies using MovieLens 100K ratings.

Team: Aya, Malak and Douae.

## Implemented so far

- Rating model and sparse rating data indexed by user and movie.
- Cosine and Pearson similarity calculations.
- Rating averages, a popularity baseline, and RMSE/precision-at-k metrics.
- Unit tests for ratings, similarity calculations, metrics and recommendations.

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

The JavaFX setup is committed first. The application classes and resources are
being prepared in a follow-up commit. The launch command and screen descriptions
below apply once those files are available.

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
