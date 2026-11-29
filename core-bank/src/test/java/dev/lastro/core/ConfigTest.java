package dev.lastro.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

/** O mesmo application.yaml serve no computador, no Docker e no Render. */
class ConfigTest {

    private StandardEnvironment environment(Map<String, Object> variables) throws Exception {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().addFirst(new MapPropertySource("variaveis", variables));
        new YamlPropertySourceLoader().load("app", new ClassPathResource("application.yaml"))
                .forEach(source -> environment.getPropertySources().addLast(source));
        return environment;
    }

    @Test
    void localDefaults() throws Exception {
        StandardEnvironment env = environment(Map.of());
        assertThat(env.getProperty("spring.datasource.url")).isEqualTo("jdbc:postgresql://localhost:5433/lastro");
        assertThat(env.getProperty("server.port")).isEqualTo("8080");
    }

    @Test
    void renderGivesTheDatabaseInPartsAndChoosesThePort() throws Exception {
        StandardEnvironment env = environment(Map.of("DB_HOST", "dpg-x", "DB_PORT", "5432", "DB_NAME", "lastro", "PORT", "10000"));
        assertThat(env.getProperty("spring.datasource.url")).isEqualTo("jdbc:postgresql://dpg-x:5432/lastro");
        assertThat(env.getProperty("server.port")).isEqualTo("10000");
    }

    @Test
    void wholeUrlAndExplicitPortWin() throws Exception {
        StandardEnvironment env = environment(Map.of("CORE_DB_URL", "jdbc:postgresql://postgres:5432/lastro",
                "DB_HOST", "ignorado", "CORE_PORT", "8081", "PORT", "10000"));
        assertThat(env.getProperty("spring.datasource.url")).isEqualTo("jdbc:postgresql://postgres:5432/lastro");
        assertThat(env.getProperty("server.port")).isEqualTo("8081");
    }
}
