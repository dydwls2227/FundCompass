package com.fundcompass.chat;

import com.fundcompass.program.chunk.ChunkRepository;
import com.fundcompass.program.chunk.ChunkRepository.Hit;
import com.fundcompass.program.embedding.GeminiEmbeddingClient;
import com.fundcompass.program.service.EvidenceVerifier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 질문과 관련된 공고문 문단을 찾는다. 어느 공고에서 찾을지는 호출자가 판정으로 정한다 */
@Slf4j
@Component
public class ChunkSearcher {

    private static final int FETCH = 20;
    private static final int PER_PROGRAM = 2;
    static final int LIMIT = 6;

    private final ChunkRepository repository;
    private final GeminiEmbeddingClient client;

    public ChunkSearcher(ChunkRepository repository,
                         @Qualifier("queryEmbeddingClient") GeminiEmbeddingClient client) {
        this.repository = repository;
        this.client = client;
    }

    public boolean enabled() {
        return client.enabled();
    }

    /** 여러 공고에서 찾는다. 한 공고가 결과를 독차지하지 않게 공고당 개수를 제한한다 */
    public List<Hit> searchAcross(String question, Collection<Long> programIds) {
        return diversify(repository.search(embed(question), programIds, FETCH));
    }

    /**
     * 공고 하나에서 찾는다. 아직 임베딩하지 않은 문단이 있거나 임베딩에 실패하면 글자가 얼마나 겹치는지로 고른다.
     * 뜻이 같은 다른 낱말은 놓치지만, 찾을 수 없다고 답하는 것보다 낫다.
     */
    public List<Hit> searchWithin(String question, long programId) {
        if (client.enabled() && repository.countPending(programId) == 0) {
            try {
                return repository.search(embed(question), List.of(programId), LIMIT);
            } catch (RuntimeException e) {
                log.warn("질문 임베딩 실패 - 글자 겹침으로 대체 (programId={}): {}", programId, e.getMessage());
            }
        }
        return rankByOverlap(question, repository.findAll(programId));
    }

    private float[] embed(String question) {
        return client.embed(question, GeminiEmbeddingClient.TASK_QUERY);
    }

    static List<Hit> diversify(List<Hit> hits) {
        Map<Long, Integer> counts = new HashMap<>();
        List<Hit> result = new ArrayList<>();
        for (Hit hit : hits) {
            if (result.size() < LIMIT && counts.merge(hit.programId(), 1, Integer::sum) <= PER_PROGRAM) {
                result.add(hit);
            }
        }
        return result;
    }

    /** 질문의 두 글자 조각이 문단에 몇 개나 들어 있는가. 조사가 붙어도 낱말이 맞는다 */
    static List<Hit> rankByOverlap(String question, List<Hit> chunks) {
        String text = EvidenceVerifier.squeeze(question).replaceAll("[^\\p{L}\\p{N}]", "");
        Set<String> grams = new HashSet<>();
        for (int i = 0; i + 2 <= text.length(); i++) {
            grams.add(text.substring(i, i + 2));
        }
        Map<Long, Long> scores = new HashMap<>();
        for (Hit chunk : chunks) {
            String body = EvidenceVerifier.squeeze(chunk.heading() + chunk.content());
            scores.put(chunk.id(), grams.stream().filter(body::contains).count());
        }
        // 정렬이 안정적이라 점수가 같으면 문서 앞쪽(개요)이 먼저 온다
        return chunks.stream()
                .sorted(Comparator.comparingLong((Hit h) -> scores.get(h.id())).reversed())
                .limit(LIMIT).toList();
    }
}
