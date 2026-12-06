package de.ibourk.validator;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.hl7.fhir.utilities.npm.NpmPackage;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** The resource profiles the bundled profile packages define, so a client can offer them in a selector. */
@Service
public class ProfileCatalog {

    /** @param pkg the package the profile comes from */
    public record Entry(String url, String name, String type, String pkg) {
    }

    private List<Entry> entries;

    /** Read on first use: it opens every profile package once more and is only needed by the selector. */
    public synchronized List<Entry> list() throws IOException {
        if (entries == null) {
            entries = read();
        }
        return entries;
    }

    private List<Entry> read() throws IOException {
        var mapper = JsonMapper.builder().build();
        var found = new ArrayList<Entry>();
        for (var pkg : FhirPackages.PROFILE_PACKAGES) {
            try (InputStream in = getClass().getClassLoader().getResourceAsStream(pkg.resource())) {
                var folder = NpmPackage.fromPackage(in).getFolders().get("package");
                for (String file : folder.listFiles()) {
                    if (!file.startsWith("StructureDefinition-") || !file.endsWith(".json")) {
                        continue;
                    }
                    JsonNode sd = mapper.readTree(folder.fetchFile(file));
                    // profiles of resources only: not extensions, data types or logical models
                    if (sd.path("kind").asString().equals("resource")
                            && sd.path("derivation").asString().equals("constraint")) {
                        found.add(new Entry(sd.path("url").asString(), sd.path("name").asString(),
                                sd.path("type").asString(), pkg.name()));
                    }
                }
            }
        }
        found.sort(Comparator.comparing(Entry::pkg).thenComparing(Entry::name));
        return List.copyOf(found);
    }
}
