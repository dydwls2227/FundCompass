package com.fundcompass.program.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** 로컬 DB의 age_mentioned를 채운다. LLM 호출 0회 */
@Tag("manual")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class AgeMentionScanManualTest {

    @Autowired AgeMentionScanner scanner;

    @Test
    @DisplayName("나이 문구 훑기")
    void 훑기() {
        System.out.println("나이 문구: " + scanner.scan());
    }
}
