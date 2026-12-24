package com.fundcompass.program.chunk;

import com.fundcompass.program.chunk.TextChunker.Chunk;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TextChunkerTest {

    @Test
    @DisplayName("소제목에서 나누고 그 소제목을 기억한다")
    void 소제목() {
        String text = "□ 지원대상\n" + "○ 경기도에 사업장을 둔 창업 7년 이내 기업입니다.\n".repeat(8)
                + "□ 제출서류\n" + "○ 사업자등록증 사본 1부와 사업계획서 1부를 냅니다.\n".repeat(8);
        List<Chunk> chunks = TextChunker.split(text);
        assertThat(chunks).extracting(Chunk::heading).containsExactly("□ 지원대상", "□ 제출서류");
        assertThat(chunks.get(1).content()).startsWith("□ 제출서류");
    }

    @Test
    @DisplayName("긴 글은 600자 이하로 나누고, 빠지는 줄이 없다")
    void 긴_글() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 200; i++) {
            text.append("○ ").append(i).append("번째 안내 문장은 서로 다른 내용을 담고 있습니다.\n");
        }
        List<Chunk> chunks = TextChunker.split(text.toString());
        String all = String.join("\n", chunks.stream().map(Chunk::content).toList());
        assertThat(chunks).allMatch(c -> c.content().length() <= TextChunker.MAX_CHARS);
        for (int i = 0; i < 200; i++) {
            assertThat(all).contains("○ " + i + "번째");
        }
    }

    @Test
    @DisplayName("줄바꿈 없는 긴 표도 나눈다")
    void 한_줄() {
        List<Chunk> chunks = TextChunker.split("가나다라마바사아자차".repeat(300));
        assertThat(chunks).hasSizeGreaterThan(4).allMatch(c -> c.content().length() <= TextChunker.MAX_CHARS);
        assertThat(chunks.getLast().end()).isEqualTo(3000);
    }

    @Test
    @DisplayName("위치는 원문의 그 자리를 가리킨다")
    void 위치() {
        String text = "□ 개요\n" + "내용이 있는 문장을 여러 번 적어 봅니다.\n".repeat(60);
        for (Chunk c : TextChunker.split(text)) {
            assertThat(text.substring(c.start(), c.end()).strip()).isEqualTo(c.content());
        }
    }

    @Test
    @DisplayName("신청서 양식부터는 넣지 않고, 앞쪽의 붙임 안내는 양식으로 보지 않는다")
    void 양식() {
        String body = "○ 신청 자격과 지원 내용을 자세히 안내하는 문장입니다.\n".repeat(60);
        String text = "[붙임 1] 참고하세요\n" + body + "[서식 1] 신청서\n성명 생년월일 주소 연락처를 적는 칸\n".repeat(20);
        List<Chunk> chunks = TextChunker.split(text);
        assertThat(chunks).noneMatch(c -> c.content().contains("성명 생년월일"));
        assertThat(chunks.getFirst().content()).contains("참고하세요");
    }

    @Test
    @DisplayName("빈칸과 기호뿐인 문단은 버린다")
    void 빈칸() {
        assertThat(TextChunker.split("□ □ □ ────────── ( ) ( ) ....... □ □ 성명 ______")).isEmpty();
        assertThat(TextChunker.split(null)).isEmpty();
    }

    @Test
    @DisplayName("양식만 담은 파일을 가려내고, 공고문을 함께 담은 파일은 남긴다")
    void 양식_파일() {
        assertThat(ChunkBatchService.isFormFile("(붙임1)서식집.hwp")).isTrue();
        assertThat(ChunkBatchService.isFormFile("모집공고 및 신청서.hwp")).isFalse();
        assertThat(ChunkBatchService.isFormFile(null)).isFalse();
    }
}
