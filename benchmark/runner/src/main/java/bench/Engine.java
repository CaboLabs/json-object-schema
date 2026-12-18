package bench;

import java.util.List;

/** A validator of one schema language, behind the interface the benchmark uses. */
interface Engine {

    /** Name of the validator and its version, as shown in the report. */
    String name();

    /** The schema language: "json-schema" or "oojs". */
    String language();

    /** Loads a schema. {@code root} is the name of the type of the documents (used by OOJS only). */
    Compiled compile(String schemaText, String root) throws Exception;

    interface Compiled {
        /** Converts the document to the representation the validator works on (not part of the timing). */
        Object parse(String json) throws Exception;

        /** The errors found in the document. */
        List<Found> validate(Object parsed);
    }

    /**
     * An error, located on a node of the document. {@code at} is a JSON Pointer to the node that is wrong; for a
     * missing property or a property that is not allowed, the pointer of that property.
     */
    record Found(String at, String keyword) {
    }
}
