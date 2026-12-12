SHOW INDEX FROM ratings;
SHOW INDEX FROM movies;

/*1. Title search (count + page)*/
EXPLAIN SELECT COUNT(*) FROM movies m WHERE LOWER(m.title) LIKE '%story%';
EXPLAIN SELECT m.movie_id, m.title, m.release_year FROM movies m
        WHERE LOWER(m.title) LIKE '%story%' ORDER BY m.title, m.movie_id LIMIT 20 OFFSET 0;

/*2. Browse without a filter (stable ordering, deep page)*/
EXPLAIN SELECT m.movie_id, m.title, m.release_year FROM movies m ORDER BY m.title, m.movie_id LIMIT 20 OFFSET 1000;

/*3. Genre filter*/
EXPLAIN SELECT m.movie_id, m.title FROM movies m
        WHERE EXISTS (SELECT 1 FROM movie_genres g WHERE g.movie_id = m.movie_id AND g.genre_id IN (1, 3))
        ORDER BY m.title, m.movie_id LIMIT 20 OFFSET 0;

/*4. Genres of the movies on one page*/
EXPLAIN SELECT mg.movie_id, g.name FROM movie_genres mg JOIN genres g ON g.genre_id = mg.genre_id
        WHERE mg.movie_id IN (1, 2, 3, 4, 5, 6, 7, 8, 9, 10) ORDER BY mg.movie_id, g.name;

/*5. Count and average for the movies on one page*/
EXPLAIN SELECT movie_id, COUNT(*), AVG(rating) FROM ratings
        WHERE movie_id IN (1, 2, 3, 4, 5, 6, 7, 8, 9, 10) GROUP BY movie_id;

/*6. Popular onboarding candidates (EXPLAIN ANALYZE also shows real timings)*/
EXPLAIN ANALYZE SELECT r.movie_id, COUNT(*) AS rating_count, AVG(r.rating) AS average_rating
                FROM ratings r
                WHERE NOT EXISTS (SELECT 1 FROM ratings own WHERE own.user_id = 1 AND own.movie_id = r.movie_id)
                GROUP BY r.movie_id ORDER BY rating_count DESC, average_rating DESC, r.movie_id LIMIT 20;

/*7. Movies co-rated with one movie*/
EXPLAIN ANALYZE SELECT r2.movie_id, COUNT(*) AS overlap
                FROM ratings r1 JOIN ratings r2 ON r2.user_id = r1.user_id AND r2.movie_id <> r1.movie_id
                WHERE r1.movie_id = 50 GROUP BY r2.movie_id HAVING overlap >= 5 ORDER BY overlap DESC, r2.movie_id LIMIT 20;

/*8. Rating write path and onboarding count*/
EXPLAIN SELECT rating FROM ratings WHERE user_id = 1 AND movie_id = 50;
EXPLAIN SELECT COUNT(*) FROM ratings WHERE user_id = 1;

/*9. HEAVY: all co-rated pairs over the whole table. EXPLAIN only (no ANALYZE: it would run the whole query).*/
EXPLAIN SELECT r1.movie_id AS first_movie, r2.movie_id AS second_movie, COUNT(*) AS overlap
        FROM ratings r1 JOIN ratings r2 ON r2.user_id = r1.user_id AND r2.movie_id > r1.movie_id
        GROUP BY r1.movie_id, r2.movie_id HAVING overlap >= 5 ORDER BY overlap DESC, first_movie, second_movie LIMIT 100;
