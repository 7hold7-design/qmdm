package com.qmdm.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenAPIConfig {

    @Bean
    public OpenAPI customOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("QMDM API")
                        .description("Qurity Mobile Device Management - REST API documentation")
                        .version("1.0.0")
                        .contact(new Contact()
                                .name("QMDM Team")
                                .email("team@qurity.kz")
                                .url("https://github.com/7hold7-design/qmdm"))
                        .license(new License()
                                .name("MIT License")
                                .url("https://opensource.org/licenses/MIT")));
    }
}
