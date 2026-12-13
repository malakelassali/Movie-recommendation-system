# Recommendation results

We compare the popularity baseline, user-based and item-based filtering with
cosine and Pearson similarity, and matrix factorization.

## How we compare them

We use MovieLens 100K's `u1.base` for training (80,000 ratings) and `u1.test`
for testing (20,000 ratings). A seeded 10% split inside the training set chooses
the settings. We then train again on all 80,000 training ratings. Test ratings
are never used to choose settings, train factors, or build similarity caches.

RMSE measures rating error, so lower is better. Precision@10 counts held-out
ratings of at least 4 stars among ten recommendations, so higher is better.
Already rated movies are excluded. All methods use the same 456 eligible users:
each has a relevant test rating and at least ten unrated candidates.

## Results

| Method | RMSE | Precision@10 | Fallbacks |
| --- | ---: | ---: | ---: |
| Popularity | 1.033411 | 0.001096 | 0.00% |
| User cosine | 0.975403 | 0.011623 | 0.16% |
| User Pearson | 0.974310 | 0.019737 | 0.30% |
| Item cosine | 1.090325 | 0.063596 | 30.97% |
| Item Pearson | 1.095856 | 0.068202 | 29.45% |
| Matrix factorization | 0.946552 | 0.130263 | 0.16% |

Matrix factorization does best on both measures in this split. User Pearson
slightly improves rating error over user cosine. The item methods rank more
relevant movies than the user methods here, but have higher rating error and
use fallback predictions much more often.

The user methods adjust neighbours' ratings around their own means. The item
methods use deviations from movie means and a saved pool of similar movies.
Matrix factorization learns user and movie factors with seeded SGD. Its factors
are numeric components, not labels such as genres.

Validation chose 20 neighbours and a minimum overlap of 2 for both similarity
methods. The item pool holds up to 100 neighbours per movie. Their fallback
smoothing is 10; the baseline selected 0. Matrix factorization selected 10
factors, a learning rate of 0.005, regularization of 0.02, and 33 epochs.
The full candidate settings and selected settings are in `reference.json`.

The app now starts with these selected settings. Its live ratings can differ
from this fixed evaluation split, so its scores and accuracy can differ too.

Fallbacks use the popularity score when a user, movie, or useful rating support
is missing. They remain in the RMSE calculation. The baseline's own predictions
are not counted as fallbacks. Explanations mark these cases rather than inventing
support from neighbours.

These results cover one dataset and one split. Unrated movies have no known
relevance, so low precision does not mean every other recommendation is bad.
We have not measured significance across multiple splits or collected user feedback.

## Time spent

These are seconds from one local Windows run with JDK 26.0.1, targeting Java 21.
Tuning includes all validation candidates. Training is the final fit, and scoring
includes 20,000 test predictions and all 456 users' top-ten rankings.

| Method | Tuning | Training | Scoring |
| --- | ---: | ---: | ---: |
| Popularity | 0.12 | <0.01 | 0.55 |
| User cosine | 40.01 | <0.01 | 42.81 |
| User Pearson | 43.65 | <0.01 | 38.27 |
| Item cosine | 30.52 | 19.24 | 5.06 |
| Item Pearson | 32.11 | 18.04 | 4.17 |
| Matrix factorization | 2.14 | 1.10 | 0.48 |

User-based filtering finds neighbours while scoring, which explains its small
training time. Item similarities are built during training and reused for scoring.
Matrix factorization trains once before scoring. These measurements are not
single-request UI latency or fixed performance limits; timings vary by machine.
The Training screen keeps the last completed factor model until a new run finishes.
Recommendations from an older model are marked and offer a reminder to retrain.
It also keeps one item-similarity cache per metric. A change in ratings rebuilds
the caches; a change in similarity settings rebuilds the affected metric.

In a separate cache check on the same 80,000 training ratings, the first build
took 14.2 seconds for cosine and 27.2 seconds for Pearson. Repeated scoring for
one user took 73 ms and 10 ms respectively, returning the same scores and
explanations. These are service timings, without database or UI loading.

## Checking accuracy

Put the original `u1.base`, `u1.test`, and `u.item` files in
`data/movielens/ml-100k`, then run:

```powershell
.\mvnw.cmd test -Paccuracy
```

On Linux or macOS, use `./mvnw test -Paccuracy`. The command runs unit tests,
evaluates all six methods with seed 42, and compares the results with
`evaluation/reference.json`. It needs JDK 21 or newer and no database.

The build fails if RMSE increases by more than 0.000001 or precision@10 drops
by more than 0.000001 for any method. These are absolute limits, chosen to allow
small rounding differences in this seeded run. Better scores pass. Different
file hashes, settings, splits, scoring rules, selected settings or epochs,
test counts, or eligible users require a separately reviewed reference.
Missing methods and invalid scores also fail the check.

The file hashes use the original bytes, including line endings. File paths,
Git details and timings can differ between machines. The check never rewrites
the reference. Review intentional scoring changes before updating it.

For Jenkins, run the same command with the dataset available on the agent.
Use `-Daccuracy.data=/path/to/ml-100k` for another data location. Publish
`target/surefire-reports/*.xml` as test results and archive
`target/accuracy/evaluation.json` and `target/accuracy/evaluation.csv`, even if
the accuracy check fails. Maven returns a nonzero exit status on failure.

To compare reports without running the evaluation again:

```powershell
.\mvnw.cmd org.codehaus.mojo:exec-maven-plugin:3.5.0:java '-Dexec.mainClass=com.movierecommender.evaluation.AccuracyCheckCli' '-Dexec.args=evaluation/reference.json target/accuracy/evaluation.json'
```

The profile also accepts `accuracy.output`, `accuracy.reference`,
`accuracy.rmseIncrease` and `accuracy.precisionDrop` as Maven properties.
Keep the default limits in CI unless a change has been reviewed.
