package com.fundcompass.program.embedding;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 키별로 임베딩 클라이언트를 따로 만든다. 이유는 {@link EmbeddingProperties} 참조.
 */
@Slf4j
@Configuration
@EnableConfigurationProperties(EmbeddingProperties.class)
public class EmbeddingConfig {

    @Bean
    public GeminiEmbeddingClient documentEmbeddingClient(EmbeddingProperties properties) {
        GeminiEmbeddingClient client = new GeminiEmbeddingClient(
                properties.documentApiKey(), properties.model(), properties.dimensions(), 60_000);
        log.info("공고 임베딩 {} - model={}", client.enabled() ? "활성" : "비활성", properties.model());
        return client;
    }

    @Bean
    public GeminiEmbeddingClient queryEmbeddingClient(EmbeddingProperties properties) {
        GeminiEmbeddingClient client = new GeminiEmbeddingClient(
                properties.queryApiKey(), properties.model(), properties.dimensions(), 5_000);
        log.info("니즈 랭킹 {}", client.enabled() ? "활성" : "비활성 - 기존 정렬 사용");
        return client;
    }
}
