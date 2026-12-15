package org.oojs;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** A single instance-validation error. */
public final class ValidationError {
    /** RFC 6901 JSON Pointer; the instance root is the empty string {@code ""} (§9.2). */
    public final String path;
    public final String code;
    public final String message;
    /**
     * Code-specific details (§9.1), e.g. {@code missingProperty} for
     * {@code MISSING_REQUIRED}. Empty when the code defines none; never null.
     */
    public final Map<String, Object> params;

    public ValidationError(String path, String code, String message) {
        this(path, code, message, Collections.emptyMap());
    }

    public ValidationError(String path, String code, String message, Map<String, Object> params) {
        this.path = path;
        this.code = code;
        this.message = message;
        this.params = params == null || params.isEmpty()
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new LinkedHashMap<>(params));
    }

    @Override
    public String toString() {
        // The root pointer is "", which would print as ": [CODE] ...". Show a
        // readable label instead; the path field itself stays "".
        String where = path.isEmpty() ? "(root)" : path;
        return where + ": [" + code + "] " + message;
    }
}
