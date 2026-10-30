package com.fundcompass.program.embedding;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * F6 의미 기반 랭킹용 임베딩 설정.
 *
 * <p><b>키를 두 개로 나눈다.</b> 공고 임베딩은 기업마당 공개 문서만 보내지만, 니즈 문장
 * ("카페 인테리어 자금이 필요해요")은 사용자가 쓴 글이다. F5 설명 생성과 같은 기준으로
 * 사용자 데이터가 나가는 경로만 별도 키를 쓴다.
 *
 * @param model          임베딩 모델 ID
 * @param dimensions     출력 차원. V8 마이그레이션의 {@code vector(768)}과 같아야 한다
 * @param documentApiKey 공고 임베딩용 키. 비어 있으면 배치를 돌릴 수 없다
 * @param queryApiKey    니즈 문장 임베딩용 키. 비어 있으면 랭킹 없이 기존 순서를 쓴다
 */
@ConfigurationProperties(prefix = "fundcompass.embedding")
public record EmbeddingProperties(
        String model,
        Integer dimensions,
        String documentApiKey,
        String queryApiKey
) {
    public static final int DB_DIMENSIONS = 768;

    public EmbeddingProperties {
        model = (model == null || model.isBlank()) ? "gemini-embedding-001" : model;
        dimensions = dimensions == null ? DB_DIMENSIONS : dimensions;
        if (dimensions != DB_DIMENSIONS) {
            // 컬럼 차원과 다르면 INSERT가 실패한다. 기동 시점에 알리는 편이 낫다
            throw new IllegalArgumentException(
                    "fundcompass.embedding.dimensions 는 " + DB_DIMENSIONS + " 이어야 합니다 (V8 vector 컬럼)");
        }
    }
}
