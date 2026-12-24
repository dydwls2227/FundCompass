package com.fundcompass.program.chunk;

import com.fundcompass.program.repository.ProgramRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.Arrays;
import java.util.List;

/**
 * 문단 나누기와 임베딩을 손으로 돌린다. <b>로컬 DB를 바꾸고, 임베딩은 API 비용이 든다.</b>
 *
 * <pre>./gradlew test -Pmanual --tests '*ChunkBatchManualTest.나누기'
 * ./gradlew test -Pmanual --tests '*ChunkBatchManualTest.임베딩' -Dbatch.size=500</pre>
 */
@Tag("manual")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class ChunkBatchManualTest {

    @Autowired ChunkBatchService service;
    @Autowired ProgramRepository programRepository;

    @Test
    @DisplayName("접수 중 공고 전체, 또는 -Dprogram.ids 로 지정한 공고를 문단으로 나눈다")
    void 나누기() {
        System.out.println("문단: " + (ids().isEmpty() ? service.rebuildOpen()
                : service.rebuild(programRepository.findAllById(ids()))));
    }

    /** 무료 한도는 분당 100개라 기본 간격을 31초(50개씩)로 둔다 */
    @Test
    @DisplayName("임베딩")
    void 임베딩() {
        System.out.println("임베딩: " + service.embedPending(ids(),
                Integer.getInteger("batch.size", Integer.MAX_VALUE), Long.getLong("batch.interval", 31_000)));
    }

    private List<Long> ids() {
        String ids = System.getProperty("program.ids");
        return ids == null ? List.of() : Arrays.stream(ids.split(",")).map(Long::valueOf).toList();
    }
}
