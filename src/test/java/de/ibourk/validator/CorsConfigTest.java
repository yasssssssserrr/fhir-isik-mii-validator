package de.ibourk.validator;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;

class CorsConfigTest {

    /** CorsRegistry only exposes its result to subclasses. */
    private static Map<String, CorsConfiguration> mappingsFor(String... origins) {
        var registry = new CorsRegistry() {
            Map<String, CorsConfiguration> mappings() {
                return getCorsConfigurations();
            }
        };
        new CorsConfig(origins).addCorsMappings(registry);
        return registry.mappings();
    }

    @Test
    void isOffWhenNoOriginIsConfigured() {
        assertThat(mappingsFor()).isEmpty();
    }

    @Test
    void allowsTheConfiguredOriginsOnTheApiOnly() {
        var mappings = mappingsFor("http://localhost:5173", "https://viewer.example");

        assertThat(mappings).containsOnlyKeys("/api/**");
        CorsConfiguration config = mappings.get("/api/**");
        assertThat(config.getAllowedOrigins()).containsExactly("http://localhost:5173", "https://viewer.example");
        assertThat(config.getAllowedMethods()).containsExactlyInAnyOrder("GET", "POST");
    }
}
