-- 5 users, 6 movies. Edit so ratings match B's TinyMovieFixture exactly.
INSERT INTO genres (genre_id, name) VALUES (1,'Action'),(2,'Comedy'),(3,'Drama');

INSERT INTO users (user_id, display_name) VALUES
                                              (1,'User 1'),(2,'User 2'),(3,'User 3'),(4,'User 4'),(5,'User 5');

INSERT INTO movies (movie_id, title, release_year) VALUES
                                                       (1,'Alpha Run',1995),(2,'Beta Laughs',1996),(3,'Gamma Story',1994),
                                                       (4,'Delta Force',1997),(5,'Epsilon Days',1993),(6,'Zeta Night',1998);

INSERT INTO movie_genres (movie_id, genre_id) VALUES
                                                  (1,1),(2,2),(3,3),(4,1),(4,3),(5,2),(6,3);

INSERT INTO ratings (user_id, movie_id, rating, rated_at) VALUES
                                                              (1,1,5,'2024-01-01 10:00:00'),(1,2,3,'2024-01-01 10:01:00'),(1,3,4,'2024-01-01 10:02:00'),
                                                              (2,1,4,'2024-01-02 10:00:00'),(2,2,2,'2024-01-02 10:01:00'),(2,4,5,'2024-01-02 10:02:00'),
                                                              (3,2,5,'2024-01-03 10:00:00'),(3,3,1,'2024-01-03 10:01:00'),(3,5,4,'2024-01-03 10:02:00'),
                                                              (4,1,2,'2024-01-04 10:00:00'),(4,4,4,'2024-01-04 10:01:00'),(4,6,3,'2024-01-04 10:02:00'),
                                                              (5,3,5,'2024-01-05 10:00:00'),(5,5,3,'2024-01-05 10:01:00'),(5,6,4,'2024-01-05 10:02:00');
