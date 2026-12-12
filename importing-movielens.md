# Importing MovieLens 100K

## 1. Get the data

Download ml-100k.zip from https://grouplens.org/datasets/movielens/100k/ and unzip it so the files sit in data/movielens/ml-100k/ (this folder is git-ignored):

* data/movielens/ml-100k/u.genre
* data/movielens/ml-100k/u.user
* data/movielens/ml-100k/u.item
* data/movielens/ml-100k/u.data

Use the files exactly as downloaded. The import checksum covers their raw bytes, and u.item must stay ISO-8859-1 (editing and re-saving them can change the bytes or the encoding).

## 2. Start MySQL and configure the connection
* docker compose up -d

db.properties must exist (copy db.properties.example, see the README).

## 3. Run the import

From the project root:

* ./mvnw compile org.codehaus.mojo:exec-maven-plugin:3.5.0:java "-Dexec.mainClass=com.movierecommender.data.MovieLensImportCommand" "-Dexec.args=data/movielens/ml-100k"

An optional second argument names another settings file: "-Dexec.args=data/movielens/ml-100k path/to/db.properties".

The command applies the Flyway migrations first, then imports. Expected output for a fresh database:

MovieLens import complete.
* Genres:        19
* Users:         943
* Movies:        1682
* Ratings:       100000

Exit code 0 means imported or already imported, 1 means invalid input data, 2 means a usage, configuration or database problem.

## Behaviour

* Repeat import: the SHA-256 checksum of the four files is stored in import_log. Running the same files again changes nothing and says so.
* Invalid input: every file is parsed and cross-checked before the first write. The error names the file and line (for example u.data line 3: rating must be between 1 and 5 but was 6) and nothing is imported.
* Database errors: all inserts and the import_log row are one transaction, so a failure half way rolls everything back.
* Other data present: importing into a database that already holds users, movies, genres or ratings (including the tiny test seed) is refused, to avoid ID collisions.
* Mapping: users get the display name User <id>; age, gender, occupation and zip are validated but not stored. The (YYYY) stays in the title; the release year comes from the release date (empty means NULL). The 19 genre flags in u.item become movie_genres rows. Rating timestamps are Unix seconds, stored as UTC. The next profile created in the app gets ID 944.

##  Reset the demo database

* docker compose down -v
* docker compose up -d

then run the import command again.
