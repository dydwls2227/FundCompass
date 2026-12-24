package com.fundcompass.chat;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param minSimilarity     찾기에서 근거로 인정할 최소 유사도. 근거는 {@code docs/eval}의 상담 측정 결과다
 * @param requestsPerMinute IP 하나가 1분에 보낼 수 있는 질문 수
 */
@ConfigurationProperties(prefix = "fundcompass.chat")
public record ChatProperties(double minSimilarity, int requestsPerMinute) {}
