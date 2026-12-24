package com.fundcompass.eval;

import com.fundcompass.matching.domain.FounderProfile;
import com.fundcompass.matching.domain.ConditionResult;
import com.fundcompass.matching.domain.EligibilityVerdict;
import com.fundcompass.matching.domain.FounderStage;
import com.fundcompass.matching.domain.MatchResult;
import com.fundcompass.matching.domain.RevenueBand;
import com.fundcompass.matching.service.EligibilityMatcher;
import com.fundcompass.program.repository.ProgramEligibilityRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 판정 정답표 100쌍(공고 20 × 프로필 5)으로 엔진을 채점한다. LLM 호출 0회.
 *
 * <p>공고 ID가 로컬 DB에 묶여 있어 {@code manual}이다.
 * <pre>./gradlew test -Pmanual --tests '*GoldenVerdictEvalTest' -Deval.out=/tmp/eval.txt</pre>
 *
 * <p>정답은 엔진 결과를 보기 전에 원문만 읽고 적었다. 상태가 {@code DRAFT}인 동안의 수치는
 * 사람이 검토하지 않은 정답 기준이라는 점을 함께 적어야 한다.
 */
@Tag("manual")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class GoldenVerdictEvalTest {

    private static final Path GOLDEN = Path.of("docs/eval/golden-verdicts.json");

    @Autowired ProgramEligibilityRepository eligibilityRepository;
    @Autowired EligibilityMatcher matcher;
    @Autowired ObjectMapper objectMapper;

    @Test
    @DisplayName("정답표 100쌍 채점")
    void 채점() throws Exception {
        assumeTrue(Files.exists(GOLDEN), "정답표는 내부 문서라 저장소에 없다: " + GOLDEN);
        JsonNode golden = objectMapper.readTree(Files.readString(GOLDEN));
        LocalDate asOf = LocalDate.parse(golden.get("asOf").asString());

        List<EligibilityVerdict[]> pairs = new ArrayList<>();
        StringBuilder misses = new StringBuilder();
        for (JsonNode pair : golden.get("pairs")) {
            long programId = pair.get("programId").asLong();
            String profileId = pair.get("profile").asString();
            EligibilityVerdict expected = EligibilityVerdict.valueOf(pair.get("verdict").asString());
            var row = eligibilityRepository.findByProgramId(programId).orElseThrow();
            MatchResult result = matcher.match(
                    row, toProfile(golden.get("profiles").get(profileId)), asOf);
            pairs.add(new EligibilityVerdict[]{expected, result.verdict()});
            if (expected != result.verdict()) {
                misses.append(String.format("%d-%s 정답 %s / 엔진 %s | %s%n",
                        programId, profileId, expected, result.verdict(), reasons(result)));
            }
        }

        assertThat(pairs).hasSize(100);
        String report = VerdictScore.of(pairs).report("정답표 " + golden.get("status").asString())
                + "\n불일치\n" + misses;
        System.out.println(report);
        String out = System.getProperty("eval.out");
        if (out != null) {
            Files.writeString(Path.of(out), report);
        }
    }

    /** 엔진이 적격이 아니라고 본 이유만 */
    private String reasons(MatchResult result) {
        StringBuilder sb = new StringBuilder();
        for (ConditionResult c : result.conditions()) {
            switch (c.verdict()) {
                case VIOLATED -> sb.append("[위반 ").append(c.label()).append(": ")
                        .append(c.requirement()).append("] ");
                case UNKNOWN -> {
                    if (c.blocksEligibility()) {
                        sb.append("[미상 ").append(c.label()).append(": ").append(c.unknownReason()).append("] ");
                    }
                }
                case SATISFIED -> sb.append("(충족 ").append(c.label()).append(") ");
            }
        }
        return sb.toString();
    }

    private FounderProfile toProfile(JsonNode p) {
        Set<String> types = new LinkedHashSet<>();
        p.get("businessTypes").forEach(type -> types.add(type.asString()));
        return new FounderProfile(
                YearMonth.parse(p.get("birthYearMonth").asString()),
                FounderStage.valueOf(p.get("founderStage").asString()),
                p.get("foundedOn").isNull() ? null : LocalDate.parse(p.get("foundedOn").asString()),
                p.get("revenueBand").isNull() ? null : RevenueBand.valueOf(p.get("revenueBand").asString()),
                p.get("employeeCount").isNull() ? null : p.get("employeeCount").asInt(),
                text(p, "province"), text(p, "city"), text(p, "industryName"),
                types);
    }

    private String text(JsonNode node, String field) {
        return node.get(field).isNull() ? null : node.get(field).asString();
    }
}
