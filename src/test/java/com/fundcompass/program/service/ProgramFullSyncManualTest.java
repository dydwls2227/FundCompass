package com.fundcompass.program.service;

import com.fundcompass.program.repository.ProgramRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@Tag("manual")
@SpringBootTest
public class ProgramFullSyncManualTest {
    @Autowired
    private ProgramRepository programRepository;
    @Autowired
    private ProgramSyncService programSyncService;

    @Test
    @DisplayName("전체 공고를 수집한다.")
    void 전체_수집() {
        var result = programSyncService.sync(0);

        System.out.println("=".repeat(60));
        System.out.println("수집 결과: " + result);
        System.out.println("DB 총 건수: " + programRepository.count());
        System.out.println("=".repeat(60));
    }

    @Test
    @DisplayName("전체 공고를 강제로 다시 채운다 (스키마 변경 후 사용)")
    void 강제_재수집() {
        var result = programSyncService.sync(0, true);

        System.out.println("=".repeat(60));
        System.out.println("강제 재수집 결과: " + result);
        System.out.println("=".repeat(60));
    }
}
