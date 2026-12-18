package org.oojs;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Equality of JSON values (spec §6.6), used by {@code uniqueItems} and {@code enum}.
 *
 * <p>Numbers are equal when they have the same mathematical value, whatever their notation: {@code 1},
 * {@code 1.0}, {@code 1.00} and {@code 1e0} are the same value. A number is always compared as a
 * {@link BigDecimal}, never as a {@code float} or a {@code double}.
 *
 * <p>The digits that the comparison sees are the digits of the number the caller passed: a number that the JSON
 * parser has already rounded to a {@code double} cannot be told apart from the double it was rounded to.
 */
final class JsonValues {

    private JsonValues() {}

    /** Stands for the JSON {@code null} in a canonical form, because collections may hold {@code null} badly. */
    private static final Object NULL = new Object();

    /** The mathematical value of a number, as a {@link BigDecimal}. Returns {@code null} for NaN and infinities. */
    static BigDecimal decimal(Number n) {
        if (n instanceof BigDecimal) return (BigDecimal) n;
        if (n instanceof BigInteger) return new BigDecimal((BigInteger) n);
        if (n instanceof Integer || n instanceof Long || n instanceof Short || n instanceof Byte) {
            return BigDecimal.valueOf(n.longValue());
        }
        if (n instanceof Double || n instanceof Float) {
            double d = n.doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) return null;
            // the shortest decimal that identifies the double ("0.1" for 0.1), not its exact binary expansion
            return new BigDecimal(n.toString());
        }
        return new BigDecimal(n.toString());
    }

    /** True when both numbers have the same mathematical value. */
    static boolean sameNumber(Number a, Number b) {
        BigDecimal x = decimal(a);
        BigDecimal y = decimal(b);
        return x != null && y != null && x.compareTo(y) == 0;
    }

    /**
     * A form of the value such that two values are equal (§6.6) exactly when their canonical forms are
     * {@code equals}, and with a consistent {@code hashCode}. Numbers become a {@code BigDecimal} without trailing
     * zeros; objects become a map and arrays a list of canonical forms. A string, a boolean and a number are
     * never equal to one another.
     */
    static Object canonical(Object value) {
        if (value == null) return NULL;
        if (value instanceof Number) {
            BigDecimal d = decimal((Number) value);
            if (d == null) return value;   // NaN and infinities are not JSON; keep them apart from any number
            return d.signum() == 0 ? BigDecimal.ZERO : d.stripTrailingZeros();
        }
        if (value instanceof Map) {
            Map<String, Object> out = new HashMap<>();
            for (Map.Entry<?, ?> e : ((Map<?, ?>) value).entrySet()) {
                out.put(String.valueOf(e.getKey()), canonical(e.getValue()));
            }
            return out;
        }
        if (value instanceof List) {
            List<Object> out = new ArrayList<>();
            for (Object item : (List<?>) value) out.add(canonical(item));
            return out;
        }
        return value;   // String, Boolean
    }
}
