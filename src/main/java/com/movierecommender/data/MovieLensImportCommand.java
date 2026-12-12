package com.movierecommender.data;

import com.movierecommender.dao.Database;
import com.movierecommender.dao.DbConfig;
import com.movierecommender.dao.RepositoryException;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Command line entry point: migrates the database, then imports the MovieLens 100K folder.
 *
 * <pre>
 * Usage: MovieLensImportCommand &lt;ml-100k-folder&gt; [db.properties]
 * Exit codes: 0 imported or already imported, 1 bad input data, 2 usage/configuration/database problem.
 * </pre>
 */
public final class MovieLensImportCommand {

    private static final String USAGE = "Usage: MovieLensImportCommand <ml-100k-folder> [path/to/db.properties]";

    private MovieLensImportCommand() {
    }

    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    static int run(String[] args, PrintStream out, PrintStream err) {
        if (args.length < 1 || args.length > 2) {
            err.println(USAGE);
            return 2;
        }
        Path folder = Path.of(args[0]);
        try {
            DbConfig config = args.length == 2 ? DbConfig.load(Path.of(args[1])) : DbConfig.loadDefault();
            new DatabaseMigrator(config.url(), config.user(), config.password()).migrate();
            ImportSummary summary = new MovieLensImporter(new Database(config)).importFrom(folder);
            print(out, folder, summary);
            return 0;
        } catch (ImportException e) {
            err.println("Import failed: " + e.getMessage());
            err.println("Nothing was imported.");
            return 1;
        } catch (RepositoryException e) {
            err.println("Import failed: " + e.getMessage());
            return 2;
        } catch (RuntimeException e) {
            err.println("Import failed: " + e);
            return 2;
        }
    }

    private static void print(PrintStream out, Path folder, ImportSummary s) {
        out.println(s.alreadyImported()
                ? "These MovieLens files were already imported. Nothing was changed."
                : "MovieLens import complete.");
        out.println("  Source:        " + folder.toAbsolutePath());
        out.println("  Checksum:      " + s.checksum());
        out.println("  Genres:        " + s.genres());
        out.println("  Users:         " + s.users());
        out.println("  Movies:        " + s.movies());
        out.println("  Genre links:   " + s.movieGenreLinks());
        out.println("  Ratings:       " + s.ratings());
        out.println(String.format(Locale.ROOT, "  Time:          %.1f s", s.elapsed().toMillis() / 1000.0));
        if (s.alreadyImported()) {
            out.println("  (counts above are what the database currently holds)");
        }
    }
}
