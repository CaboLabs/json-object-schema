package org.oojs;

import org.oojs.model.Schema;
import org.oojs.model.TypeDef;

import java.util.*;

/**
 * The types that exist for a validation against one schema (§10.5): the types of
 * that schema, from all its packages. Nothing else loaded in the registry is visible.
 */
final class Scope {

    private final Map<String, TypeDef> byDiscriminatorValue = new HashMap<>();
    private final Set<TypeDef> types = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<TypeDef> supertypes = Collections.newSetFromMap(new IdentityHashMap<>());

    static Scope of(Schema schema) {
        Scope scope = new Scope();
        for (TypeDef type : schema.types.values()) {
            String dv = type.getEffectiveDiscriminatorValue();
            TypeDef existing = scope.byDiscriminatorValue.putIfAbsent(dv, type);
            if (existing != null) {
                throw new SchemaError("discriminator value '" + dv + "' is used by both "
                        + describe(existing) + " and " + describe(type) + " in schema '" + schema.schemaId
                        + "'; it must be unique across the schema");
            }
            scope.types.add(type);
            if (type.supertype != null) scope.supertypes.add(type.supertype);
        }
        return scope;
    }

    private static String describe(TypeDef type) {
        return "type '" + type.name + "'"
                + (type.packageName != null ? " of package '" + type.packageName + "'" : "");
    }

    TypeDef lookup(String discriminatorValue) {
        return byDiscriminatorValue.get(discriminatorValue);
    }

    boolean contains(TypeDef type) {
        return types.contains(type);
    }

    boolean hasSubtypes(TypeDef type) {
        return supertypes.contains(type);
    }
}
