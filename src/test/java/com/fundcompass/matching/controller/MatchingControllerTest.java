package com.fundcompass.matching.controller;

import com.fundcompass.program.domain.DeadlineType;
import com.fundcompass.program.domain.Program;
import com.fundcompass.program.domain.ProgramEligibility;
import com.fundcompass.program.domain.ProgramSource;
import com.fundcompass.program.repository.ProgramEligibilityRepository;
import com.fundcompass.program.repository.ProgramRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * F3 → F4 엔드포인트를 실제 HTTP로 검사한다. LLM 호출 0회, DB가 비어 있어도 통과한다(CI).
 *
 * <p>컨트롤러가 이 프로젝트의 첫 API 표면이라 직렬화·검증이 실제로 도는지 확인이 필요하다.
 * 특히 {@code ConditionResult}의 record 중첩과 enum 직렬화는 컴파일만으로는 알 수 없다.
 */
@SpringBootTest
class MatchingControllerTest {

    @Autowired WebApplicationContext context;
    @Autowired ProgramRepository programRepository;
    @Autowired ProgramEligibilityRepository eligibilityRepository;

    private MockMvc mockMvc() {
        return MockMvcBuilders.webAppContextSetup(context).build();
    }

    private static final String 소상공인 = """
            {
              "foundedOn": "2024-03-01",
              "revenueBand": "UNDER_3",
              "employeeCount": 3,
              "province": "경상북도",
              "city": "포항시",
              "businessTypes": ["소상공인"]
            }
            """;

    @Test
    @Transactional
    @DisplayName("적격 공고를 마감 임박순으로 내려준다")
    void 적격_조회() throws Exception {
        LocalDate today = LocalDate.now();
        적격_공고("테스트 공고 늦은 마감", today.plusDays(2));
        적격_공고("테스트 공고 빠른 마감", today.plusDays(1));

        String body = mockMvc().perform(post("/api/matches")
                        .param("verdict", "ELIGIBLE")
                        .param("limit", "100")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(소상공인))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verdict").value("ELIGIBLE"))
                .andExpect(jsonPath("$.counts.ELIGIBLE").exists())
                .andExpect(jsonPath("$.items[0].conditions").isArray())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        List<String> names = JsonPath.read(body, "$.items[*].name");
        assertThat(names).containsSubsequence("테스트 공고 빠른 마감", "테스트 공고 늦은 마감");
    }

    /** 위 소상공인 프로필이 지역과 유형을 모두 충족하는 공고. 테스트가 끝나면 롤백된다 */
    private void 적격_공고(String name, LocalDate endDate) {
        Program program = programRepository.save(Program.builder()
                .source(ProgramSource.BIZINFO).sourceId("TEST-" + name).name(name)
                .deadlineType(DeadlineType.FIXED_PERIOD).applyEndDate(endDate).build());
        eligibilityRepository.save(ProgramEligibility.succeeded(program.getId(), """
                {
                  "age": {"status": "UNKNOWN", "minInclusive": true, "maxInclusive": true},
                  "regions": {"status": "SPECIFIED", "values": ["경상북도"], "evidence": "경상북도 소재"},
                  "businessTypes": {"status": "SPECIFIED", "values": ["소상공인"], "evidence": "소상공인 대상"}
                }
                """, "test", "test", 0, 0, List.of(), List.of()));
    }

    @Test
    @DisplayName("빈 프로필도 200이다 — 비로그인 부분 입력 허용 (F11)")
    void 빈_프로필() throws Exception {
        MvcResult result = mockMvc().perform(post("/api/matches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andReturn();

        System.out.println("빈 프로필 집계: " + result.getResponse().getContentAsString()
                .replaceAll("\"items\".*", "\"items\": [...]}"));
    }

    @Test
    @DisplayName("미래 창업일은 400으로 거른다")
    void 잘못된_창업일() throws Exception {
        mockMvc().perform(post("/api/matches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"foundedOn\":\"2099-01-01\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("limit은 상한으로 잘린다")
    void limit_상한() throws Exception {
        MvcResult result = mockMvc().perform(post("/api/matches")
                        .param("limit", "9999")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(소상공인))
                .andExpect(status().isOk())
                .andReturn();

        int items = result.getResponse().getContentAsString().split("\"programId\"", -1).length - 1;
        assertThat(items).isLessThanOrEqualTo(100);
        System.out.printf("limit=9999 요청 -> %d건 반환 (상한 100)%n", items);
    }

    @Test
    @DisplayName("응답 시간 측정 — 요청마다 1,447건을 판정한다")
    void 응답_시간() throws Exception {
        long total = 0;
        int runs = 5;
        for (int i = 0; i < runs; i++) {
            long started = System.currentTimeMillis();
            mockMvc().perform(post("/api/matches")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(소상공인))
                    .andExpect(status().isOk());
            total += System.currentTimeMillis() - started;
        }
        System.out.printf("평균 응답 %,dms (%d회)%n", total / runs, runs);
    }
}
