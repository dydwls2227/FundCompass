package com.fundcompass.program.service;

import com.fundcompass.program.infra.dto.YouthPolicyResponse.YouthPolicyItem;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

/**
 * API 키 없이 저장해 둔 온통청년 응답으로 로컬 DB를 채운다. <b>로컬 DB를 바꾼다.</b>
 *
 * <pre>./gradlew test -Pmanual --tests '*YouthPolicySnapshotManualTest' -Dyouth.snapshot=/경로/youth.json</pre>
 * 파일은 {@code youthPolicyList} 배열이며 <b>전체 목록</b>이어야 한다.
 */
@Tag("manual")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class YouthPolicySnapshotManualTest {

    @Autowired YouthPolicySyncService syncService;
    @Autowired ObjectMapper objectMapper;

    @Test
    @DisplayName("스냅샷 적재")
    void 적재() throws Exception {
        YouthPolicyItem[] items = objectMapper.readValue(
                Files.readString(Path.of(System.getProperty("youth.snapshot"))), YouthPolicyItem[].class);
        System.out.println("온통청년 스냅샷: " + syncService.save(List.of(items), LocalDate.now()));
    }
}
