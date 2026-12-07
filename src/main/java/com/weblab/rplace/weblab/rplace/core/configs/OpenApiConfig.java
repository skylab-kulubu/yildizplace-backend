package com.weblab.rplace.weblab.rplace.core.configs;

import io.swagger.v3.core.util.ObjectMapperFactory;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The API description at /v3/api-docs (springdoc), built from the controllers. Every endpoint is
 * under /api (not the platform's /v1); the session is the user_token cookie, never a bearer token.
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI placeOpenApi() {
        // swagger-core reads the classes with Jackson 3, which also takes constructor parameter names
        // as properties (an extra write-only "isUsed" on UserToken). With Jackson 2's defaults the
        // description stays the one Spring Boot 3 produced.
        ObjectMapperFactory.setJackson2Compatibility(true);
        return new OpenAPI()
                .info(new Info()
                        .title("YıldızPlace API")
                        .description("SKY LAB YıldızPlace backend. Oturum user_token çereziyle (HttpOnly); "
                                + "mail ya da e-skylab ile açılır. Erişim kuralları ve ret kodları README'de.")
                        .license(new License().name("MIT")))
                .addServersItem(new Server().url("https://place-api.yildizskylab.com"));
    }
}
