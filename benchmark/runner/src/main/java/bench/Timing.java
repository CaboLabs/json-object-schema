package bench;

import org.openjdk.jmh.results.format.ResultFormatType;
import org.openjdk.jmh.runner.Runner;
import org.openjdk.jmh.runner.options.OptionsBuilder;

import java.util.ArrayList;
import java.util.List;

/**
 * Runs CaseBenchmark for every combination of case, schema variant and validator.
 * Arguments: [forks warmupIterations measurementIterations [caseNamePrefix]]; default 2 3 5 and all the cases.
 * Results: build/jmh-features.json, or the file named by RESULT.
 */
public class Timing {

    public static void main(String[] args) throws Exception {
        int forks = args.length > 0 ? Integer.parseInt(args[0]) : 2;
        int warmup = args.length > 1 ? Integer.parseInt(args[1]) : 3;
        int measure = args.length > 2 ? Integer.parseInt(args[2]) : 5;
        String prefix = args.length > 3 ? args[3] : "";
        // ENGINES: regular expression on validator names; RESULT: the output file.
        String engines = System.getenv("ENGINES");
        String result = System.getenv().getOrDefault("RESULT", "build/jmh-features.json");
        List<String> configs = new ArrayList<>();
        for (Cases.Case c : Cases.load()) {
            if (!c.name().startsWith(prefix)) {
                continue;
            }
            for (Cases.Variant v : c.variants()) {
                for (Engine e : Cases.enginesFor(v)) {
                    if (engines != null && !e.name().matches(engines)) {
                        continue;
                    }
                    configs.add(c.name() + "|" + v.id() + "|" + e.name());
                }
            }
        }
        new Runner(new OptionsBuilder()
                .include(CaseBenchmark.class.getSimpleName())
                .param("config", configs.toArray(new String[0]))
                .forks(forks).warmupIterations(warmup).warmupTime(org.openjdk.jmh.runner.options.TimeValue.seconds(1))
                .measurementIterations(measure).measurementTime(org.openjdk.jmh.runner.options.TimeValue.seconds(1))
                .result(result).resultFormat(ResultFormatType.JSON)
                .build()).run();
    }
}
