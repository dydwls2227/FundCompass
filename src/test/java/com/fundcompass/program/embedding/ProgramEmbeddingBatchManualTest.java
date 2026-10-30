package com.fundcompass.program.embedding;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * 공고 임베딩 배치를 손으로 돌린다. <b>API 비용이 드므로 기본으로 꺼져 있다.</b>
 *
 * <pre>
 *   대상 확인(API 호출 없음):
 *     ./gradlew test --tests '*ProgramEmbeddingBatchManualTest*' -Dembedding.run=true
 *   실제 임베딩(기본 전체, 건수 지정 가능):
 *     ./gradlew test --tests '*ProgramEmbeddingBatchManualTest.임베딩' -Dembedding.run=true -Dbatch.size=100
 * </pre>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@EnabledIfSystemProperty(named = "embedding.run", matches = "true")
class ProgramEmbeddingBatchManualTest {

    private static final int BATCH_SIZE = Integer.getInteger("batch.size", Integer.MAX_VALUE);

    @Autowired ProgramEmbeddingBatchService batchService;
    @Autowired ProgramEmbeddingRepository embeddingRepository;

    @Test
    @DisplayName("대상 확인 (API 호출 없음)")
    void 대상_확인() {
        var targets = batchService.findTargets();
        System.out.println("=".repeat(72));
        System.out.printf("임베딩 대기 %,d건 / 저장된 임베딩 %,d건%n",
                targets.size(), embeddingRepository.count());
        targets.stream().limit(3).forEach(t ->
                System.out.printf("%n[programId=%d]%n%s%n", t.programId(), t.text()));
        System.out.println("=".repeat(72));
    }

    @Test
    @DisplayName("임베딩")
    void 임베딩() {
        var result = batchService.embedPending(BATCH_SIZE);
        System.out.println("=".repeat(72));
        System.out.println("배치 결과: " + result);
        if (result.quotaExceeded()) {
            System.out.println("⚠️ 쿼터 소진으로 중단 — 다시 실행하면 남은 건부터 이어집니다");
        }
        System.out.println("=".repeat(72));
    }
}
