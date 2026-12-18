package org.oojs.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** An OOJS type definition. */
public final class TypeDef {
    public final String name;
    public final String schemaId;
    public final boolean abstractType;
    public final String extendsName;
    public final String discriminatorValue;
    public final String title;
    public final String description;

    public Map<String, PropertyDef> ownProperties = new LinkedHashMap<>();
    public List<String> ownRequired = new ArrayList<>();
    /** Names of own properties declared with {@code "redefines": true} (§6.5). */
    public java.util.Set<String> ownRedefines = new java.util.LinkedHashSet<>();
    public TypeDef supertype = null;
    /** Name of the package that declares this type; null in a single-file schema. */
    public String packageName = null;

    public TypeDef(String name, String schemaId, boolean abstractType, String extendsName,
            String discriminatorValue, String title, String description) {
        this.name = name;
        this.schemaId = schemaId;
        this.abstractType = abstractType;
        this.extendsName = extendsName;
        this.discriminatorValue = discriminatorValue;
        this.title = title;
        this.description = description;
    }

    public String getEffectiveDiscriminatorValue() {
        return discriminatorValue != null ? discriminatorValue : name;
    }

    // The effective sets are the same for every call once the schema is loaded, and the validator asks for
    // both for every object it validates. They are computed once by freeze(), which the Registry calls when the
    // load of the schema has completed. Before that (while the Registry is still resolving and checking the
    // types, which also asks for them) they are computed on each call, so a partly loaded type never caches.
    // volatile: the validator may run on other threads than the one that loaded the schema.
    private volatile List<String> frozenRequired;
    private volatile Map<String, PropertyDef> frozenProperties;

    /**
     * Computes and keeps the effective required list and property set. Called once, by the Registry, when the
     * load of the schema is complete; the fields of this type and of its supertypes MUST NOT change after it.
     */
    public void freeze() {
        frozenRequired = computeRequired();
        frozenProperties = computeProperties();
    }

    /** The required properties of this type and of its supertypes, supertypes first. Unmodifiable. */
    public List<String> effectiveRequired() {
        List<String> frozen = frozenRequired;
        return frozen != null ? frozen : computeRequired();
    }

    /** The properties of this type and of its supertypes, where a redefined property replaces the inherited one. Unmodifiable. */
    public Map<String, PropertyDef> effectiveProperties() {
        Map<String, PropertyDef> frozen = frozenProperties;
        return frozen != null ? frozen : computeProperties();
    }

    private List<String> computeRequired() {
        if (supertype == null) return Collections.unmodifiableList(new ArrayList<>(ownRequired));
        List<String> result = new ArrayList<>(supertype.effectiveRequired());
        result.addAll(ownRequired);
        return Collections.unmodifiableList(result);
    }

    private Map<String, PropertyDef> computeProperties() {
        if (supertype == null) return Collections.unmodifiableMap(new LinkedHashMap<>(ownProperties));
        Map<String, PropertyDef> result = new LinkedHashMap<>(supertype.effectiveProperties());
        result.putAll(ownProperties);
        return Collections.unmodifiableMap(result);
    }

    public boolean isSubtypeOf(TypeDef other) {
        TypeDef current = this;
        while (current != null) {
            if (current == other) return true;
            current = current.supertype;
        }
        return false;
    }
}
