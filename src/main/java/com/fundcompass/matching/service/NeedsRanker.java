package com.fundcompass.matching.service;

import com.fundcompass.program.embedding.GeminiEmbeddingClient;
import com.fundcompass.program.embedding.ProgramEmbeddingRepository;
import com.fundcompass.program.embedding.ProgramEmbeddingText;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * F6 — 사용자의 니즈 문장과 공고의 의미 유사도. <b>판정하지 않는다.</b>
 *
 * <p>기획서 원칙 — *"룰 엔진이 결정하고, LLM은 설명한다"* — 은 유사도에도 그대로 적용된다.
 * "음식점 창업 지원"과 "음식점 폐업 지원"은 의미상 매우 가깝지만 자격은 정반대다.
 * 유사도 0.9가 "받을 수 있다"의 근거가 될 수 없으므로, 이 값은 <b>이미 판정된 공고의 순서</b>를
 * 정하는 데만 쓴다. 적격이 부적격보다 앞서는 것은 유사도와 무관하게 유지된다.
 *
 * <p>실패해도 매칭은 계속된다. 키가 없거나 API가 실패하면 빈 결과를 돌려주고,
 * 호출자는 기존 순서(마감 임박순)를 쓴다.
 */
@Slf4j
@Service
public class NeedsRanker {

    /** 같은 니즈로 탭을 오갈 때마다 API를 부르지 않도록 둔다 */
    static final int CACHE_SIZE = 256;

    private final GeminiEmbeddingClient client;
    private final ProgramEmbeddingRepository embeddingRepository;

    /**
     * 키는 니즈 원문이 아니라 해시다. 사용자가 쓴 문장을 서버 메모리에 남기지 않는다(F13).
     */
    private final Map<String, float[]> cache = Collections.synchronizedMap(
            new LinkedHashMap<>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, float[]> eldest) {
                    return size() > CACHE_SIZE;
                }
            });

    public NeedsRanker(@Qualifier("queryEmbeddingClient") GeminiEmbeddingClient client,
                       ProgramEmbeddingRepository embeddingRepository) {
        this.client = client;
        this.embeddingRepository = embeddingRepository;
    }

    public boolean enabled() {
        return client.enabled();
    }

    /**
     * @return 공고 ID → 코사인 유사도. 랭킹을 쓸 수 없으면 빈 맵
     */
    public Map<Long, Double> similarities(String needs, Collection<Long> programIds) {
        if (needs == null || needs.isBlank() || !client.enabled() || programIds.isEmpty()) {
            return Map.of();
        }
        try {
            return embeddingRepository.similarities(queryVector(needs.trim()), programIds);
        } catch (Exception e) {
            log.warn("니즈 랭킹 실패 - 기존 정렬로 대체: {}", e.getMessage());
            return Map.of();
        }
    }

    private float[] queryVector(String needs) {
        String key = ProgramEmbeddingText.hash(needs, client.model(), client.dimensions());
        float[] cached = cache.get(key);
        if (cached != null) {
            return cached;
        }
        // 잠금 밖에서 호출한다. 동시에 같은 니즈가 들어오면 두 번 부를 수 있지만 결과는 같다
        float[] vector = client.embed(needs, GeminiEmbeddingClient.TASK_QUERY);
        cache.put(key, vector);
        return vector;
    }
}
