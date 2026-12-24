package com.fundcompass.program.service;

import com.fundcompass.matching.domain.EligibilityVerdict;
import com.fundcompass.matching.domain.FounderProfile;
import com.fundcompass.matching.domain.FounderStage;
import com.fundcompass.matching.domain.MatchResult;
import com.fundcompass.matching.domain.UnknownReason;
import com.fundcompass.matching.service.BusinessTypeTaxonomy;
import com.fundcompass.matching.service.EligibilityMatcher;
import com.fundcompass.matching.service.RegionNormalizer;
import com.fundcompass.program.domain.ConditionStatus;
import com.fundcompass.program.domain.DeadlineType;
import com.fundcompass.program.domain.ProgramEligibility;
import com.fundcompass.program.infra.dto.YouthPolicyResponse.YouthPolicyItem;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** 온통청년 변환 규칙. 비정상 값이 "조건 없음"이 되지 않는지가 핵심이다 */
class YouthPolicyMapperTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 25);
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final YouthPolicyMapper mapper = new YouthPolicyMapper();
    private final EligibilityMatcher matcher =
            new EligibilityMatcher(objectMapper, new RegionNormalizer(), new BusinessTypeTaxonomy());

    private YouthPolicyItem item(String min, String max, String limited, String zip, String period) {
        return new YouthPolicyItem("20260101", "청년 창업 지원", "설명 <b>강조</b>", "지원 내용", period,
                min, max, limited, null, null, null, null, null, "용인시", "용인시", null,
                "javascript:alert(1)", "https://example.go.kr/a", null, zip);
    }

    private MatchResult judge(YouthPolicyItem item, String province) {
        var e = mapper.toEligibility(item);
        FounderProfile profile = new FounderProfile(YearMonth.of(1995, 3), FounderStage.FOUNDED,
                LocalDate.of(2024, 1, 1), null, null, province, null, null, Set.of("소상공인"));
        return matcher.match(ProgramEligibility.fromApiFields(1L,
                objectMapper.writeValueAsString(e.extraction()), "t", e.invalidFields()), profile, TODAY);
    }

    @Test
    @DisplayName("0세~0세는 제한 없음이 아니라 비정상 값이다")
    void 나이_0_0() {
        var e = mapper.toEligibility(item("0", "0", "Y", "41460", null));
        assertThat(e.extraction().age()).isNull();
        assertThat(e.invalidFields()).contains("age");
        assertThat(judge(item("0", "0", "Y", "41460", null), "경기도").conditions())
                .filteredOn(c -> c.field().equals("age"))
                .allMatch(c -> c.unknownReason() == UnknownReason.SOURCE_INVALID);
    }

    @Test
    @DisplayName("한쪽만 0이면 그쪽 제한이 없는 것이고, N이면 나이 제한이 없다")
    void 나이() {
        var upper = mapper.toEligibility(item("0", "39", "Y", null, null)).extraction().age();
        assertThat(upper.min()).isNull();
        assertThat(upper.max()).isEqualTo(39.0);
        assertThat(mapper.toEligibility(item("0", "0", "N", null, null)).extraction().age().status())
                .isEqualTo(ConditionStatus.NOT_REQUIRED);
        assertThat(mapper.toEligibility(item("40", "19", "Y", null, null)).invalidFields()).contains("age");
    }

    @Test
    @DisplayName("지역이 비었거나 모르는 코드면 전국으로 보지 않는다")
    void 지역_비정상() {
        assertThat(mapper.toEligibility(item("19", "39", "Y", "", null)).invalidFields()).contains("regions");
        assertThat(mapper.toEligibility(item("19", "39", "Y", "99999", null)).invalidFields()).contains("regions");
    }

    @Test
    @DisplayName("시군구 일부만 있으면 시도 전체로 넓히지 않는다")
    void 지역_일부() {
        YouthPolicyItem partial = item("19", "39", "Y", "41460", null);
        assertThat(judge(partial, "경기도").verdict()).isEqualTo(EligibilityVerdict.NEEDS_REVIEW);
        assertThat(judge(partial, "부산광역시").verdict()).isEqualTo(EligibilityVerdict.INELIGIBLE);
    }

    @Test
    @DisplayName("전국과 시도 전체, 2026년에 생긴 통합특별시 코드를 읽는다")
    void 지역_전체() {
        String nationwide = "11110,26110,27110,28110,29110,30110,31110,36110,41110,51110,43110,44110,52110,46110,47110,48110,50110";
        assertThat(mapper.toEligibility(item("19", "39", "Y", nationwide, null)).extraction().regions().values())
                .containsExactly("전국");
        String busan = IntStream.range(0, 16).mapToObj(i -> "26" + (110 + i)).collect(Collectors.joining(","));
        assertThat(mapper.toEligibility(item("19", "39", "Y", busan, null)).extraction().regions().values())
                .containsExactly("부산광역시");
        assertThat(judge(item("19", "39", "Y", "12170", null), "광주광역시").verdict())
                .isEqualTo(EligibilityVerdict.NEEDS_REVIEW);
    }

    @Test
    @DisplayName("API가 주지 않는 조건이 있으므로 나이와 지역이 맞아도 적격이라고 하지 않는다")
    void 적격_금지() {
        String busan = IntStream.range(0, 16).mapToObj(i -> "26" + (110 + i)).collect(Collectors.joining(","));
        MatchResult result = judge(item("19", "39", "Y", busan, null), "부산광역시");
        assertThat(result.satisfied()).extracting("field").contains("age", "regions");
        assertThat(result.verdict()).isEqualTo(EligibilityVerdict.NEEDS_REVIEW);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource(nullValues = "-", value = {
            "20260101 ~ 20261231,2026-12-31",
            "20260101 ~ 20260630\\N20270101 ~ 20271231,2027-12-31",
            "20250101 ~ 20250630\\N20260101 ~ 20260131,2026-01-31",
            "20261301 ~ 20261399,-",
            "상시,-"})
    @DisplayName("신청기간: 아직 안 끝난 차수를 고르고, 못 읽으면 상시가 아니라 미상이다")
    void 기간(String raw, LocalDate end) {
        var program = mapper.toEntity(item("19", "39", "Y", null, raw), TODAY);
        assertThat(program.getApplyEndDate()).isEqualTo(end);
        assertThat(program.getDeadlineType())
                .isEqualTo(end == null ? DeadlineType.UNKNOWN : DeadlineType.FIXED_PERIOD);
    }

    @Test
    @DisplayName("웹 주소가 아닌 링크와 본문의 태그를 그대로 싣지 않는다")
    void 안전한_값() {
        var program = mapper.toEntity(item("19", "39", "Y", null, null), TODAY);
        assertThat(program.getDetailUrl()).isEqualTo("https://example.go.kr/a");
        assertThat(program.getSummaryHtml()).contains("&lt;b&gt;").doesNotContain("<b>");
    }
}
