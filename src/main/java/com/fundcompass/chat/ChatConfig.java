package com.fundcompass.chat;

import com.fundcompass.matching.config.ExplanationProperties;
import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 상담 답변용 모델. 사용자의 질문이 나가는 경로이므로 설명 생성과 같은 유료 키를 쓴다.
 * 설명과 달리 창의성이 필요 없고(온도 0) 인용까지 담아야 해서 출력 한도가 더 크다.
 */
@Configuration
@EnableConfigurationProperties(ChatProperties.class)
public class ChatConfig implements WebMvcConfigurer {

    /** 보통 2~5초면 답이 온다. 넘으면 끊고 한 번만 다시 묻는다({@link AnswerGenerator}) */
    private static final int TIMEOUT_MS = 12_000;

    private final ChatRateLimiter rateLimiter;

    public ChatConfig(ChatProperties properties) {
        this.rateLimiter = new ChatRateLimiter(properties.requestsPerMinute());
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(rateLimiter).addPathPatterns("/api/chat", "/api/programs/*/chat");
    }

    @Bean
    public ChatClient consultationChatClient(ExplanationProperties properties) {
        if (!properties.enabled()) {
            return null;
        }
        Client client = Client.builder()
                .apiKey(properties.apiKey())
                .vertexAI(false)          // 명시하지 않으면 GCP 과금 경로로 넘어갈 수 있다
                .httpOptions(HttpOptions.builder().timeout(TIMEOUT_MS)
                        // SDK가 속으로 여러 번 재시도하면 사용자는 40초 가까이 기다리게 된다
                        .retryOptions(HttpRetryOptions.builder().attempts(1).build()).build())
                .build();
        return ChatClient.builder(GoogleGenAiChatModel.builder()
                .genAiClient(client)
                .options(GoogleGenAiChatOptions.builder()
                        .model(properties.model())
                        .temperature(0.0)
                        .maxOutputTokens(2048)
                        .thinkingBudget(0)
                        .responseMimeType("application/json")
                        .build())
                .build()).build();
    }
}
