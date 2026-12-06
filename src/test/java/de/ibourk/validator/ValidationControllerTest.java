package de.ibourk.validator;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class ValidationControllerTest {

    @Autowired
    MockMvc mvc;

    @Test
    void validResourceGives200AndValidTrue() throws Exception {
        mvc.perform(post("/api/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(ProfileValidatorTest.sample("isik-patient-valid.json")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.resourceType").value("Patient"));
    }

    @Test
    void invalidResourceStillGives200WithTheErrors() throws Exception {
        mvc.perform(post("/api/validate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(ProfileValidatorTest.sample("isik-patient-invalid.json")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.counts.error").value(3));
    }

    @Test
    void garbageGives400() throws Exception {
        mvc.perform(post("/api/validate").contentType(MediaType.APPLICATION_JSON).content("nope"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void packagesListsThePinnedVersions() throws Exception {
        mvc.perform(get("/api/packages"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profiles[0].name").value("de.gematik.isik"))
                .andExpect(jsonPath("$.profiles[0].version").value("6.0.0"))
                .andExpect(jsonPath("$.profiles[?(@.name=='ch.fhir.ig.ch-ips')].version").value("2.0.0"))
                .andExpect(jsonPath("$.profiles[?(@.name=='ch.fhir.ig.ch-emr')].version").value("1.0.0-ballot"));
    }

    @Test
    void profilesListsTheResourceProfilesOfEveryPackage() throws Exception {
        mvc.perform(get("/api/profiles"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.url=='https://gematik.de/fhir/isik/StructureDefinition/ISiKPatient')].pkg")
                        .value("de.gematik.isik"))
                .andExpect(jsonPath("$[?(@.url=='http://fhir.ch/ig/ch-ips/StructureDefinition/ch-ips-document')].type")
                        .value("Bundle"));
    }

    @Test
    void sendsNoCorsHeadersByDefault() throws Exception {
        mvc.perform(get("/api/packages").header("Origin", "http://localhost:5173"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }
}
