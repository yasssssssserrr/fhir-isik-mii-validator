package de.ibourk.validator;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.Comparator;
import org.junit.jupiter.api.Test;

class ProfileCatalogTest {

    @Test
    void listsResourceProfilesFromEveryProfilePackageSortedByPackageAndName() throws IOException {
        var entries = new ProfileCatalog().list();

        assertThat(entries).extracting(ProfileCatalog.Entry::pkg).containsAll(
                FhirPackages.PROFILE_PACKAGES.stream().map(FhirPackages.Pkg::name).toList());
        assertThat(entries).isSortedAccordingTo(
                Comparator.comparing(ProfileCatalog.Entry::pkg).thenComparing(ProfileCatalog.Entry::name));
    }

    @Test
    void doesNotListExtensionsOrDataTypeProfiles() throws IOException {
        assertThat(new ProfileCatalog().list()).extracting(ProfileCatalog.Entry::type)
                .doesNotContain("Extension", "Quantity", "Dosage");
    }

    @Test
    void everyListedProfileIsOneTheValidatorAccepts() throws IOException {
        var validator = SharedValidator.get();

        assertThat(new ProfileCatalog().list()).isNotEmpty()
                .allSatisfy(e -> assertThat(validator.knowsProfile(e.url())).as(e.url()).isTrue());
    }
}
