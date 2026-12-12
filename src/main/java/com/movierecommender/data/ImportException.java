package com.movierecommender.data;

/** Bad or unusable import input. Carries the offending file and line when there is one. */
public final class ImportException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String file;
    private final int line;

    /** Problem that is not tied to one line (missing file, non-empty database, ...). */
    public ImportException(String message) {
        super(message);
        this.file = null;
        this.line = 0;
    }

    /** line 0 means "the file as a whole". */
    public ImportException(String file, int line, String message) {
        this(file, line, message, null);
    }

    public ImportException(String file, int line, String message, Throwable cause) {
        super(describe(file, line, message), cause);
        this.file = file;
        this.line = line;
    }

    public String file() {
        return file;
    }

    public int line() {
        return line;
    }

    private static String describe(String file, int line, String message) {
        if (file == null) {
            return message;
        }
        return file + (line > 0 ? " line " + line : "") + ": " + message;
    }
}
