package tn.nutq.web;

import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcBuilderCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

/** MockMvc simule les formulaires envoyés par le navigateur sur le site local. */
@TestConfiguration(proxyBeanMethods = false)
public class NavigateurDeTest {
    @Bean
    MockMvcBuilderCustomizer origineLocale() {
        return builder -> builder.defaultRequest(get("/").header("Origin", "http://localhost"));
    }
}
