package com.fundcompass.chat;

import com.fundcompass.program.chunk.ChunkRepository;
import com.fundcompass.program.chunk.ChunkRepository.Hit;
import com.fundcompass.program.embedding.GeminiEmbeddingClient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ChunkSearcherTest {

    @Test
    @DisplayName("공고 하나에서 두 문단까지만, 모두 여섯 개까지 고른다")
    void 다양화() {
        List<Hit> hits = List.of(hit(1, 1), hit(2, 1), hit(3, 1), hit(4, 2), hit(5, 3), hit(6, 4), hit(7, 5), hit(8, 6));
        assertThat(ChunkSearcher.diversify(hits)).extracting(Hit::id).containsExactly(1L, 2L, 4L, 5L, 6L, 7L);
    }

    @Test
    @DisplayName("임베딩이 없으면 질문과 글자가 많이 겹치는 문단을 먼저 고른다")
    void 글자_겹침() {
        List<Hit> chunks = List.of(new Hit(1, 1, null, "사업 개요와 목적", 0),
                new Hit(2, 1, "□ 제출 서류", "사업계획서 1부", 0), new Hit(3, 1, null, "문의처 안내", 0));
        assertThat(ChunkSearcher.rankByOverlap("제출서류가 뭐야?", chunks).getFirst().id()).isEqualTo(2);
    }

    @Test
    @DisplayName("질문 임베딩이 실패해도 공고 하나에서는 글자 겹침으로 찾는다")
    void 임베딩_장애() {
        ChunkRepository repository = mock(ChunkRepository.class);
        GeminiEmbeddingClient client = mock(GeminiEmbeddingClient.class);
        when(client.enabled()).thenReturn(true);
        when(client.embed(anyString(), anyString())).thenThrow(new IllegalStateException("timeout"));
        when(repository.findAll(1)).thenReturn(List.of(new Hit(2, 1, "□ 제출 서류", "사업계획서 1부", 0)));
        assertThat(new ChunkSearcher(repository, client).searchWithin("제출서류?", 1)).hasSize(1);
    }

    private static Hit hit(long id, long programId) {
        return new Hit(id, programId, null, "내용", 1);
    }
}
