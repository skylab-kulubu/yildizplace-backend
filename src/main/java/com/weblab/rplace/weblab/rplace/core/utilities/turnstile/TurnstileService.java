package com.weblab.rplace.weblab.rplace.core.utilities.turnstile;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

@Service
public class TurnstileService {

    private static final String VERIFY_URL = "https://challenges.cloudflare.com/turnstile/v0/siteverify";

    private final String secretKey;

    // From Boot's builder, so the call is observed and carries traceparent and X-Request-Id.
    private final RestTemplate restTemplate;

    public TurnstileService(@Value("${turnstile.secret-key}") String secretKey, RestTemplateBuilder restTemplateBuilder) {
        this.secretKey = secretKey;
        this.restTemplate = restTemplateBuilder.build();
    }

    public boolean verifyToken(String token) {
        if (token == null || token.isEmpty()) return false;

        MultiValueMap<String, String> map = new LinkedMultiValueMap<>();
        map.add("secret", secretKey);
        map.add("response", token);

        try {
            Map response = restTemplate.postForObject(VERIFY_URL, map, Map.class);
            return (Boolean) response.get("success");
        } catch (Exception e) {
            return false;
        }
    }
}
