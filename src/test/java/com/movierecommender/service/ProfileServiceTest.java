package com.movierecommender.service;

import com.movierecommender.dao.RatingChange;
import com.movierecommender.dao.RatingRepository;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProfileServiceTest {
    private final InMemoryProfileRepository store =
            new InMemoryProfileRepository();

    private final ProfileService service =
            new RepositoryProfileService(store, store);

    @Test
    void createsDistinctProfilesAndValidatesNames() {
        var first = service.createProfile("  Douae  ");
        var second = service.createProfile("Aya");

        assertEquals("Douae", first.displayName());
        assertNotEquals(first.id(), second.id());
        assertEquals(2, service.profiles().size());

        assertThrows(
                IllegalArgumentException.class,
                () -> service.createProfile(" ")
        );

        assertEquals(2, service.profiles().size());
    }

    @Test
    void updatesDoNotInflateTenMovieOnboardingCount() {
        int user = service.createProfile("Douae").id();

        for (int movie = 1; movie <= 10; movie++) {
            service.saveRating(user, movie, 5);
        }

        assertEquals(10, service.ratingCount(user));

        var change = service.saveRating(user, 1, 2);

        assertEquals(10, change.userRatingCount());
        assertEquals(2, service.rating(user, 1).orElseThrow());
        assertEquals(11, change.ratingsRevision());
    }

    @Test
    void profilesHaveIndependentRatings() {
        int first = service.createProfile("Douae").id();
        int second = service.createProfile("Aya").id();

        service.saveRating(first, 1, 5);

        assertTrue(service.rating(second, 1).isEmpty());

        service.saveRating(second, 1, 2);

        assertEquals(5, service.rating(first, 1).orElseThrow());
        assertEquals(2, service.rating(second, 1).orElseThrow());

        assertEquals(1, service.ratingCount(first));
        assertEquals(1, service.ratingCount(second));
    }

    @Test
    void rejectsInvalidRatingsBeforeChangingData() {
        int user = service.createProfile("Douae").id();

        assertThrows(
                IllegalArgumentException.class,
                () -> service.saveRating(user, 1, 0)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> service.saveRating(user, 1, 6)
        );

        assertThrows(
                IllegalArgumentException.class,
                () -> service.saveRating(900, 1, 3)
        );

        assertEquals(0, service.ratingCount(user));
    }

    @Test
    void concurrentSavesKeepCountsAndRevisionsConsistent()
            throws Exception {
        int user = service.createProfile("Douae").id();

        var revisions = ConcurrentHashMap.<Long>newKeySet();

        try (var executor = Executors.newFixedThreadPool(4)) {
            var tasks = new java.util.ArrayList<
                    java.util.concurrent.Future<?>
                    >();

            for (int movie = 1; movie <= 40; movie++) {
                int id = movie;

                tasks.add(executor.submit(() ->
                        revisions.add(
                                service.saveRating(user, id, 4)
                                        .ratingsRevision()
                        )
                ));
            }

            for (var task : tasks) {
                task.get();
            }
        }

        assertEquals(40, service.ratingCount(user));
        assertEquals(40, revisions.size());
    }

    @Test
    void surfacesRepositoryFailuresWithoutReturningSuccess() {
        int user = service.createProfile("Douae").id();

        var failing = new RatingRepository() {
            @Override
            public RatingChange upsert(
                    int userId,
                    int movieId,
                    int stars
            ) {
                throw new IllegalStateException(
                        "Simulated save failure"
                );
            }

            @Override
            public Optional<Integer> find(
                    int userId,
                    int movieId
            ) {
                return store.find(userId, movieId);
            }

            @Override
            public int countForUser(int userId) {
                return store.countForUser(userId);
            }
        };

        var failingService = new RepositoryProfileService(
                store,
                failing
        );

        assertThrows(
                IllegalStateException.class,
                () -> failingService.saveRating(user, 1, 4)
        );

        assertTrue(service.rating(user, 1).isEmpty());
    }
}