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
