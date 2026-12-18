package bench;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.infra.Blackhole;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Time to validate, with one validator and one schema, the valid documents of a case and the invalid ones.
 * The documents are parsed before the measurement: parsing is not in the time. Schema loading is not either.
 */
@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.MICROSECONDS)
public class CaseBenchmark {

    /** "case|variant|validator", one per combination, set by Timing. */
    @Param({})
    public String config;

    private Engine.Compiled compiled;
    private final List<Object> valid = new ArrayList<>();
    private final List<Object> invalid = new ArrayList<>();

    @Setup
    public void setup() throws Exception {
        String[] parts = config.split("\\|");
        Cases.Case c = Cases.load().stream().filter(x -> x.name().equals(parts[0])).findFirst().orElseThrow();
        Cases.Variant v = c.variants().stream().filter(x -> x.id().equals(parts[1])).findFirst().orElseThrow();
        Engine e = Cases.engines().stream().filter(x -> x.name().equals(parts[2])).findFirst().orElseThrow();
        compiled = e.compile(Cases.read(v.schema()), c.root());
        for (String d : c.valid()) {
            valid.add(compiled.parse(d));
        }
        for (Cases.Invalid d : c.invalid()) {
            invalid.add(compiled.parse(d.json()));
        }
    }

    @Benchmark
    public void validDocuments(Blackhole bh) {
        for (Object d : valid) {
            bh.consume(compiled.validate(d));
        }
    }

    @Benchmark
    public void invalidDocuments(Blackhole bh) {
        for (Object d : invalid) {
            bh.consume(compiled.validate(d));
        }
    }
}
