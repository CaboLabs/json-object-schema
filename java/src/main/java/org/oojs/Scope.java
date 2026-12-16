package org.oojs;

import org.oojs.model.Schema;
import org.oojs.model.TypeDef;

import java.util.*;

/**
 * The types that exist for a validation against one schema (§10.5): the types of
 * that schema and of the schemas it imports, directly or transitively. Nothing
 * else loaded in the registry is visible.
 */
final class Scope {

    private final Map<String, TypeDef> byDiscriminatorValue = new HashMap<>();
    private final Set<TypeDef> types = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<TypeDef> supertypes = Collections.newSetFromMap(new IdentityHashMap<>());

    static Scope of(Schema schema, Map<String, Schema> loaded) {
        Scope scope = new Scope();
        Set<String> visited = new HashSet<>();
        Deque<Schema> pending = new ArrayDeque<>();
        pending.add(schema);
        while (!pending.isEmpty()) {
            Schema current = pending.remove();
            if (!visited.add(current.schemaId)) continue;
            for (TypeDef type : current.types.values()) {
                scope.add(type, schema);
            }
            for (String importedId : current.imports.values()) {
                Schema imported = loaded.get(importedId);
                if (imported != null) pending.add(imported);
            }
        }
        return scope;
    }

    private void add(TypeDef type, Schema schema) {
        String dv = type.getEffectiveDiscriminatorValue();
        TypeDef existing = byDiscriminatorValue.putIfAbsent(dv, type);
        if (existing != null) {
            throw new SchemaError("discriminator value '" + dv + "' is used by type '" + existing.name
                    + "' in schema '" + existing.schemaId + "' and by type '" + type.name
                    + "' in schema '" + type.schemaId + "', both in the scope of schema '"
                    + schema.schemaId + "'");
        }
        types.add(type);
        if (type.supertype != null) supertypes.add(type.supertype);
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
