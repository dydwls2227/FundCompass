package com.fundcompass.program.embedding;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** API·DB 없이 돈다 */
class ProgramEmbeddingTextTest {

    @Test
    @DisplayName("텍스트·모델·차원 중 하나라도 바뀌면 해시가 바뀐다")
    void 해시() {
        String base = ProgramEmbeddingText.hash("공고명: 카페 창업 지원", "gemini-embedding-001", 768);

        assertThat(base).hasSize(64)
                .isEqualTo(ProgramEmbeddingText.hash("공고명: 카페 창업 지원", "gemini-embedding-001", 768));
        assertThat(ProgramEmbeddingText.hash("공고명: 카페 창업 지원!", "gemini-embedding-001", 768)).isNotEqualTo(base);
        assertThat(ProgramEmbeddingText.hash("공고명: 카페 창업 지원", "other-model", 768)).isNotEqualTo(base);
        assertThat(ProgramEmbeddingText.hash("공고명: 카페 창업 지원", "gemini-embedding-001", 1536)).isNotEqualTo(base);
    }

    @Test
    @DisplayName("사업개요 HTML은 태그와 엔티티를 벗겨 넣는다")
    void HTML_제거() {
        assertThat(ProgramEmbeddingText.stripHtml("<p>인테리어&nbsp;<b>개선</b>   지원</p>"))
                .isEqualTo("인테리어 개선 지원");
        assertThat(ProgramEmbeddingText.stripHtml(null)).isNull();
    }

    @Test
    @DisplayName("pgvector 텍스트 표현")
    void 벡터_리터럴() {
        assertThat(ProgramEmbeddingRepository.toVectorLiteral(new float[]{0.5f, -1.0f, 0.25f}))
                .isEqualTo("[0.5,-1.0,0.25]");
    }
}
