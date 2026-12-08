package de.ibourk.validator;

import java.util.List;

/**
 * The pinned implementation guide packages, loaded from the classpath in this order. {@link #PROFILE_PACKAGES}
 * are the ones we validate against; the rest are what they depend on (see docs/ARCHITECTURE.md). hl7.fhir.r4.core
 * is not listed because HAPI ships it.
 */
public final class FhirPackages {

    public record Pkg(String name, String version) {
        public String resource() {
            return "fhir-packages/" + name + "-" + version + ".tgz";
        }
    }

    public static final List<Pkg> PROFILE_PACKAGES = List.of(
            new Pkg("de.gematik.isik", "6.0.0"),
            new Pkg("de.medizininformatikinitiative.kerndatensatz.base", "2026.0.1"),
            new Pkg("de.medizininformatikinitiative.kerndatensatz.laborbefund", "2026.0.3"),
            new Pkg("ch.fhir.ig.ch-ips", "2.0.0"),
            // STU1 ballot, open for comment until the end of 2026
            new Pkg("ch.fhir.ig.ch-emr", "1.0.0-ballot"),
            new Pkg("ch.fhir.ig.ch-etoc", "3.0.1"));

    /** Cross-version extensions; loaded for its StructureDefinitions only (see ProfileValidator). */
    public static final Pkg XVER = new Pkg("hl7.fhir.uv.xver-r5.r4", "0.1.0");

    public static final List<Pkg> DEPENDENCIES = List.of(
            new Pkg("de.medizininformatikinitiative.kerndatensatz.meta", "2026.0.0"),
            new Pkg("de.basisprofil.r4", "1.6.0"),
            new Pkg("hl7.fhir.uv.subscriptions-backport.r4", "1.1.0"),
            new Pkg("hl7.fhir.uv.extensions.r4", "5.3.0"),
            new Pkg("hl7.terminology.r4", "7.2.0"),
            new Pkg("hl7.fhir.uv.sdc", "4.0.0"),
            new Pkg("hl7.fhir.uv.ips", "2.0.0"),
            new Pkg("de.gematik.terminology", "1.0.6"),
            new Pkg("de.gematik.ti", "1.3.1"),
            new Pkg("de.fhir.medication", "1.0.7"),
            new Pkg("de.ihe-d.terminology", "3.0.1"),
            new Pkg("dvmd.kdl.r4", "2025.0.1"),
            new Pkg("ihe.formatcode.fhir", "1.4.0"),
            new Pkg("ch.fhir.ig.ch-term", "3.4.0"),
            // CH IPS and CH EMED declare CH Core 6.0.0, CH EMR declares 7.0.0-ballot; one version wins (the newest)
            new Pkg("ch.fhir.ig.ch-core", "7.0.0-ballot"),
            new Pkg("ch.fhir.ig.ch-emed", "6.0.0"),
            new Pkg("ch.fhir.ig.ch-orf", "3.0.2"));

    private FhirPackages() {
    }
}
