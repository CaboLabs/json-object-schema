package bench;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** The cases in benchmark/cases, and the combinations of schema, variant and validator to run on each. */
final class Cases {

    static final ObjectMapper MAPPER = new ObjectMapper();
    static final Path DIR = Path.of("cases");

    /** A schema of a case: the JSON Schema with oneOf (or without polymorphism), the one with if/then, or OOJS. */
    record Variant(String id, Path schema) {
    }

    record Invalid(String json, String at, String why) {
    }

    record Case(String name, String title, String root, Path dir, List<String> valid, List<Invalid> invalid) {

        List<Variant> variants() {
            List<Variant> out = new ArrayList<>();
            out.add(new Variant("json-schema", dir.resolve("json-schema.json")));
            if (Files.exists(dir.resolve("json-schema.ifthen.json"))) {
                out.add(new Variant("json-schema-ifthen", dir.resolve("json-schema.ifthen.json")));
            }
            out.add(new Variant("oojs", dir.resolve("oojs.json")));
            return out;
        }
    }

    static List<Case> load() {
        try (Stream<Path> dirs = Files.list(DIR)) {
            List<Case> out = new ArrayList<>();
            for (Path dir : dirs.filter(Files::isDirectory).sorted().toList()) {
                JsonNode meta = MAPPER.readTree(dir.resolve("case.json").toFile());
                List<String> valid = new ArrayList<>();
                for (JsonNode d : MAPPER.readTree(dir.resolve("valid.json").toFile())) {
                    valid.add(MAPPER.writeValueAsString(d));
                }
                List<Invalid> invalid = new ArrayList<>();
                for (JsonNode d : MAPPER.readTree(dir.resolve("invalid.json").toFile())) {
                    invalid.add(new Invalid(MAPPER.writeValueAsString(d.get("doc")), d.get("at").asText(), d.get("why").asText()));
                }
                out.add(new Case(dir.getFileName().toString(), meta.get("title").asText(), meta.get("root").asText(), dir, valid, invalid));
            }
            return out;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static List<Engine> engines() {
        return List.of(new NetworkntEngine(), new EveritEngine(), new JustifyEngine(), new OojsEngine());
    }

    /** The validators that read a schema of this variant. */
    static List<Engine> enginesFor(Variant v) {
        return engines().stream().filter(e -> v.id().equals("oojs") == e.language().equals("oojs")).toList();
    }

    static String read(Path p) {
        try {
            return Files.readString(p);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
