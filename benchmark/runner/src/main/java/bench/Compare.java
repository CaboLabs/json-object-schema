package bench;

import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.GZIPOutputStream;

/**
 * Checks, for every case, that each validator accepts the valid documents and rejects the invalid ones with an error
 * on the expected node, and writes the sizes of the schemas.
 */
public class Compare {

    private static final Set<String> AGGREGATE = Set.of("oneOf", "anyOf", "allOf", "if", "then", "else", "not", "schema");

    public static void main(String[] args) throws Exception {
        Files.createDirectories(Path.of("build"));
        int wrong = 0;
        try (PrintWriter verdicts = new PrintWriter("build/verdicts.tsv");
             PrintWriter sizes = new PrintWriter("build/sizes.tsv")) {
            verdicts.println("case\tvariant\tvalidator\tvalid_ok\tvalid_total\tinvalid_ok\tinvalid_at_exact\tinvalid_at_other\tinvalid_total\tproblems");
            sizes.println("case\tvariant\tbytes\tminified\tgzip");
            for (Cases.Case c : Cases.load()) {
                for (Cases.Variant v : c.variants()) {
                    String text = Cases.read(v.schema());
                    JsonNode tree = Cases.MAPPER.readTree(text);
                    byte[] min = Cases.MAPPER.writeValueAsBytes(tree);
                    sizes.println(c.name() + "\t" + v.id() + "\t" + text.getBytes().length + "\t" + min.length + "\t" + gzip(min));
                    for (Engine e : Cases.enginesFor(v)) {
                        Engine.Compiled compiled = e.compile(text, c.root());
                        int validOk = 0, invalidOk = 0, exact = 0, other = 0;
                        StringBuilder problems = new StringBuilder();
                        for (String doc : c.valid()) {
                            List<Engine.Found> errs = compiled.validate(compiled.parse(doc));
                            if (errs.isEmpty()) {
                                validOk++;
                            } else {
                                problems.append("valid document rejected: ").append(errs.get(0)).append("; ");
                            }
                        }
                        for (Cases.Invalid inv : c.invalid()) {
                            List<Engine.Found> errs = compiled.validate(compiled.parse(inv.json()));
                            if (errs.isEmpty()) {
                                problems.append("accepted: ").append(inv.why()).append("; ");
                            } else if (errs.stream().anyMatch(f -> f.at().equals(inv.at()))) {
                                invalidOk++;
                                exact++;
                            } else if (errs.stream().anyMatch(f -> f.at().startsWith(inv.at() + "/")
                                    || (inv.at().startsWith(f.at() + "/") || f.at().isEmpty()) && AGGREGATE.contains(f.keyword()))) {
                                invalidOk++;
                                other++;
                            } else {
                                problems.append("rejected elsewhere (").append(inv.why()).append(", expected ").append(inv.at())
                                        .append(", got ").append(new TreeSet<>(errs.stream().map(Engine.Found::at).toList())).append("); ");
                            }
                        }
                        boolean ok = validOk == c.valid().size() && invalidOk == c.invalid().size();
                        wrong += ok ? 0 : 1;
                        verdicts.println(String.join("\t", c.name(), v.id(), e.name(), "" + validOk, "" + c.valid().size(),
                                "" + invalidOk, "" + exact, "" + other, "" + c.invalid().size(), problems.toString().trim()));
                        System.out.printf("%-34s %-19s %-16s valid %d/%d  invalid %d/%d (exact %d)%s%n", c.name(), v.id(), e.name(),
                                validOk, c.valid().size(), invalidOk, c.invalid().size(), exact, ok ? "" : "   <-- " + problems);
                    }
                }
            }
        }
        System.out.println(wrong == 0 ? "ALL AGREE" : wrong + " combinations differ from the expected result");
    }

    private static int gzip(byte[] data) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream g = new GZIPOutputStream(out)) {
            g.write(data);
        }
        return out.size();
    }
}
