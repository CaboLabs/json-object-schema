package org.oojs.model;

import java.util.LinkedHashMap;
import java.util.Map;

/** An OOJS schema: one $id and $version, defined in one file or in one file per package. */
public final class Schema {
    public final String oojsVersion;
    public final String schemaId;
    /** Schema version, strict MAJOR.MINOR.PATCH (§4.7). */
    public final String version;
    public final String title;
    public final String description;
    public final String discriminator;
    public final boolean closedWorld;

    /** Package name to file, as declared by the schema. Empty for a single-file schema. */
    public Map<String, String> packages = new LinkedHashMap<>();
    /**
     * All the types of the schema, from all its packages. The key is the type name,
     * or {@code <package>.<TypeName>} for a name that is declared in more than one package.
     */
    public Map<String, TypeDef> types = new LinkedHashMap<>();

    public Schema(String oojsVersion, String schemaId, String version, String title, String description,
            String discriminator, boolean closedWorld) {
        this.oojsVersion = oojsVersion;
        this.schemaId = schemaId;
        this.version = version;
        this.title = title;
        this.description = description;
        this.discriminator = discriminator;
        this.closedWorld = closedWorld;
    }
}
