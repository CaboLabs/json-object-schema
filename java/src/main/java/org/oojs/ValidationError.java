package org.oojs;

/** A single instance-validation error. */
public final class ValidationError {
    /** RFC 6901 JSON Pointer; the instance root is the empty string {@code ""} (§9.2). */
    public final String path;
    public final String code;
    public final String message;

    public ValidationError(String path, String code, String message) {
        this.path = path;
        this.code = code;
        this.message = message;
    }

    @Override
    public String toString() {
        // The root pointer is "", which would print as ": [CODE] ...". Show a
        // readable label instead; the path field itself stays "".
        String where = path.isEmpty() ? "(root)" : path;
        return where + ": [" + code + "] " + message;
    }
}
