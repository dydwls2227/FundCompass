package com.fundcompass.program.infra;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "youth.api")
public record YouthPolicyProperties(String baseUrl, String key) {
    public boolean hasKey() {
        return key != null && !key.isBlank();
    }
}
