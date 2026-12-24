package com.fundcompass.program.embedding;

import com.google.genai.Client;
import com.google.genai.types.ContentEmbedding;
import com.google.genai.types.EmbedContentConfig;
import com.google.genai.types.EmbedContentResponse;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;

import java.util.ArrayList;
import java.util.List;

/**
 * Gemini 임베딩 호출. Spring AI 2.0의 Gemini 임베딩 모델은 별도 아티팩트라
 * 이미 의존성에 있는 Google GenAI SDK를 직접 쓴다({@code ExplanationConfig}와 같은 방식).
 *
 * <p>키가 없으면 {@link #enabled()}가 {@code false}이고 호출하면 예외다.
 * 호출하는 쪽이 먼저 확인하고 기능을 끈다 — 키 없이도 서비스는 동작해야 한다.
 */
public class GeminiEmbeddingClient {

    /** 문서(공고) 쪽. 검색 대상으로 임베딩한다 */
    public static final String TASK_DOCUMENT = "RETRIEVAL_DOCUMENT";
    /** 질의(니즈) 쪽. 같은 공간에서 문서와 비교되도록 질의용으로 임베딩한다 */
    public static final String TASK_QUERY = "RETRIEVAL_QUERY";

    private final Client client;
    private final String model;
    private final int dimensions;

    /** @param timeoutMs 응답을 기다릴 시간. 사용자가 기다리는 질문 쪽은 짧게 둔다 */
    public GeminiEmbeddingClient(String apiKey, String model, int dimensions, int timeoutMs) {
        this.model = model;
        this.dimensions = dimensions;
        this.client = (apiKey == null || apiKey.isBlank()) ? null
                : Client.builder()
                        .apiKey(apiKey)
                        .vertexAI(false)          // 명시하지 않으면 GCP 과금 경로로 넘어갈 수 있다
                        .httpOptions(HttpOptions.builder().timeout(timeoutMs)
                                .retryOptions(HttpRetryOptions.builder().attempts(2).build()).build())
                        .build();
    }

    public boolean enabled() {
        return client != null;
    }

    public String model() {
        return model;
    }

    public int dimensions() {
        return dimensions;
    }

    public float[] embed(String text, String taskType) {
        return embedAll(List.of(text), taskType).getFirst();
    }

    /** 여러 문장을 요청 한 번으로 임베딩한다. 결과 순서는 입력 순서와 같다 */
    public List<float[]> embedAll(List<String> texts, String taskType) {
        if (client == null) {
            throw new IllegalStateException("임베딩 API 키가 설정되지 않았습니다");
        }
        EmbedContentConfig config = EmbedContentConfig.builder()
                .taskType(taskType)
                .outputDimensionality(dimensions)
                .build();
        EmbedContentResponse response = client.models.embedContent(model, texts, config);

        List<ContentEmbedding> embeddings = response.embeddings().orElse(List.of());
        if (embeddings.size() != texts.size()) {
            throw new IllegalStateException(
                    "임베딩 개수 불일치 - 요청 " + texts.size() + " / 응답 " + embeddings.size());
        }
        List<float[]> vectors = new ArrayList<>(embeddings.size());
        for (ContentEmbedding embedding : embeddings) {
            vectors.add(toArray(embedding.values().orElse(List.of())));
        }
        return vectors;
    }

    /** 호출 한도(429)에 걸린 것인가. 저장하지 않은 것부터 나중에 이어 가면 된다 */
    public static boolean isQuota(Exception exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            String message = cause.getMessage();
            if (message != null) {
                String lower = message.toLowerCase();
                if (lower.contains("429") || lower.contains("resource_exhausted")
                        || lower.contains("quota") || lower.contains("rate limit")) {
                    return true;
                }
            }
            if (cause.getCause() == cause) {
                break;
            }
        }
        return false;
    }

    private float[] toArray(List<Float> values) {
        if (values.size() != dimensions) {
            throw new IllegalStateException(
                    "임베딩 차원 불일치 - 기대 " + dimensions + " / 응답 " + values.size());
        }
        float[] vector = new float[values.size()];
        for (int i = 0; i < vector.length; i++) {
            vector[i] = values.get(i);
        }
        return vector;
    }
}
