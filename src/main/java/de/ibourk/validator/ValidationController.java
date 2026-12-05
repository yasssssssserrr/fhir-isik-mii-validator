package de.ibourk.validator;

import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class ValidationController {

    private final ProfileValidator validator;

    public ValidationController(ProfileValidator validator) {
        this.validator = validator;
    }

    /**
     * Validates one FHIR R4 JSON resource. Without {@code profile}, the resource is checked against the profiles
     * it declares in {@code meta.profile}; with one or more {@code profile} parameters, against those canonicals.
     * A failing validation is a normal 200 response with {@code valid: false}.
     */
    @PostMapping("/validate")
    public Report validate(
            @RequestBody String json, @RequestParam(name = "profile", defaultValue = "") List<String> profiles) {
        return validator.validate(json, profiles);
    }

    /** The pinned packages this build validates against. */
    @GetMapping("/packages")
    public Map<String, List<FhirPackages.Pkg>> packages() {
        return Map.of("profiles", FhirPackages.PROFILE_PACKAGES, "dependencies", FhirPackages.DEPENDENCIES);
    }

    @ExceptionHandler(InvalidInputException.class)
    ResponseEntity<Map<String, String>> invalidInput(InvalidInputException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", e.getMessage()));
    }
}
