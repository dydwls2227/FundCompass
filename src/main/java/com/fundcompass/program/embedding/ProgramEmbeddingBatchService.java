package com.fundcompass.program.embedding;

import com.fundcompass.program.domain.ExtractionStatus;
import com.fundcompass.program.domain.Program;
import com.fundcompass.program.domain.ProgramEligibility;
import com.fundcompass.program.repository.ProgramEligibilityRepository;
import com.fundcompass.program.repository.ProgramRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 공고 임베딩 배치. 판정 대상(자격요건이 추출된 공고)만 임베딩한다 —
 * 랭킹은 판정 결과 안에서만 쓰이므로 그 밖의 공고는 벡터가 있어도 쓸 데가 없다.
 *
 * <p>내용 해시가 같으면 건너뛴다. 공고가 수정되면 해시가 바뀌어 다시 계산된다.
 * 스케줄러에 걸지 않았다 — 실행 시점은 사람이 정한다(API 비용).
 */
@Slf4j
@Service
public class ProgramEmbeddingBatchService {

    /** 요청 한 번에 보낼 문장 수. Gemini 배치 임베딩 한도(100)보다 작게 잡는다 */
    static final int CHUNK_SIZE = 50;
    private static final long CALL_INTERVAL_MS = 1_000;

    private final ProgramRepository programRepository;
    private final ProgramEligibilityRepository eligibilityRepository;
    private final ProgramEmbeddingRepository embeddingRepository;
    private final GeminiEmbeddingClient client;

    public ProgramEmbeddingBatchService(ProgramRepository programRepository,
                                        ProgramEligibilityRepository eligibilityRepository,
                                        ProgramEmbeddingRepository embeddingRepository,
                                        @Qualifier("documentEmbeddingClient") GeminiEmbeddingClient client) {
        this.programRepository = programRepository;
        this.eligibilityRepository = eligibilityRepository;
        this.embeddingRepository = embeddingRepository;
        this.client = client;
    }

    public record BatchResult(int embedded, int remaining, boolean quotaExceeded) {}

    record Target(long programId, String text, String hash) {}

    /** 다시 임베딩해야 하는 공고. API를 부르지 않는다 */
    public List<Target> findTargets() {
        Set<Long> judged = eligibilityRepository.findAll().stream()
                .filter(row -> row.getStatus() == ExtractionStatus.EXTRACTED)
                .map(ProgramEligibility::getProgramId)
                .collect(Collectors.toSet());
        Map<Long, String> existing = embeddingRepository.findContentHashes();

        List<Target> targets = new ArrayList<>();
        for (Program program : programRepository.findAllById(judged)) {
            String text = ProgramEmbeddingText.of(program);
            if (text.isBlank()) {
                continue;
            }
            String hash = ProgramEmbeddingText.hash(text, client.model(), client.dimensions());
            if (!hash.equals(existing.get(program.getId()))) {
                targets.add(new Target(program.getId(), text, hash));
            }
        }
        return targets;
    }

    public BatchResult embedPending(int limit) {
        if (!client.enabled()) {
            throw new IllegalStateException("공고 임베딩 키(fundcompass.embedding.document-api-key)가 없습니다");
        }
        List<Target> targets = findTargets();
        List<Target> batch = targets.stream().limit(limit).toList();
        int embedded = 0;
        boolean quotaExceeded = false;

        for (int from = 0; from < batch.size(); from += CHUNK_SIZE) {
            List<Target> chunk = batch.subList(from, Math.min(from + CHUNK_SIZE, batch.size()));
            try {
                List<float[]> vectors = client.embedAll(
                        chunk.stream().map(Target::text).toList(), GeminiEmbeddingClient.TASK_DOCUMENT);
                for (int i = 0; i < chunk.size(); i++) {
                    embeddingRepository.upsert(chunk.get(i).programId(), vectors.get(i),
                            client.model(), chunk.get(i).hash());
                }
                embedded += chunk.size();
                log.info("공고 임베딩 {}/{}", embedded, batch.size());
            } catch (Exception e) {
                if (isQuota(e)) {
                    // 저장하지 않은 건은 해시가 그대로라 다음 실행에서 이어진다
                    log.warn("쿼터 소진 - 배치 중단: {}", e.getMessage());
                    quotaExceeded = true;
                    break;
                }
                throw e;
            }
            sleep();
        }
        return new BatchResult(embedded, targets.size() - embedded, quotaExceeded);
    }

    private boolean isQuota(Exception exception) {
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

    private void sleep() {
        try {
            Thread.sleep(CALL_INTERVAL_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
