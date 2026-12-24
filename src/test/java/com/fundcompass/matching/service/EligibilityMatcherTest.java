package com.fundcompass.matching.service;

import com.fundcompass.matching.domain.ConditionResult;
import com.fundcompass.matching.domain.ConditionVerdict;
import com.fundcompass.matching.domain.EligibilityVerdict;
import com.fundcompass.matching.domain.FounderProfile;
import com.fundcompass.matching.domain.FounderStage;
import com.fundcompass.matching.domain.MatchResult;
import com.fundcompass.matching.domain.RevenueBand;
import com.fundcompass.matching.domain.UnknownReason;
import com.fundcompass.program.domain.ConditionStatus;
import com.fundcompass.program.domain.ProgramEligibility;
import com.fundcompass.program.infra.dto.EligibilityExtraction;
import com.fundcompass.program.infra.dto.EligibilityExtraction.ListCondition;
import com.fundcompass.program.infra.dto.EligibilityExtraction.OtherRequirement;
import com.fundcompass.program.infra.dto.EligibilityExtraction.RangeCondition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** 판정 규칙. DB·API 없이 돈다 */
class EligibilityMatcherTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 25);

    private final ObjectMapper mapper = new ObjectMapper();
    private final EligibilityMatcher matcher =
            new EligibilityMatcher(mapper, new RegionNormalizer(), new BusinessTypeTaxonomy());

    // ── 준비 ─────────────────────────────────────────────────────────────

    private static RangeCondition max(double max, boolean inclusive, String evidence) {
        return new RangeCondition(ConditionStatus.SPECIFIED, null, true, max, inclusive, evidence);
    }

    private static RangeCondition min(double min, String evidence) {
        return new RangeCondition(ConditionStatus.SPECIFIED, min, true, null, true, evidence);
    }

    private static final RangeCondition NO_RANGE =
            new RangeCondition(ConditionStatus.UNKNOWN, null, true, null, true, null);

    private static ListCondition list(String... values) {
        return new ListCondition(ConditionStatus.SPECIFIED, List.of(values), "근거 문장");
    }

    /** 나이·업력·지역·유형만 채운 공고. 나머지는 공고에 없는 조건이다 */
    private MatchResult match(FounderProfile profile, RangeCondition age, RangeCondition businessAge,
                              ListCondition regions, ListCondition types) {
        return match(profile, new EligibilityExtraction(businessAge, null, null, regions, null, types,
                List.of(), age));
    }

    private MatchResult match(FounderProfile profile, EligibilityExtraction extraction) {
        ProgramEligibility row = ProgramEligibility.succeeded(1L, mapper.writeValueAsString(extraction),
                "test", "test", 0, 0, List.of(), List.of());
        return matcher.match(row, profile, TODAY);
    }

    private static ConditionResult field(MatchResult result, String field) {
        return result.conditions().stream().filter(c -> c.field().equals(field)).findFirst().orElseThrow();
    }

    private static FounderProfile founded(String birth, LocalDate foundedOn, String province, String city,
                                          String... types) {
        return new FounderProfile(birth == null ? null : YearMonth.parse(birth), FounderStage.FOUNDED,
                foundedOn, null, null, province, city, null, Set.of(types));
    }

    private static FounderProfile pre(String birth) {
        return new FounderProfile(YearMonth.parse(birth), FounderStage.PRE_FOUNDER,
                null, null, null, "경기도", "용인시", null, Set.of());
    }

    // ── 나이 ─────────────────────────────────────────────────────────────

    @Nested
    class 나이 {

        private ConditionResult age(String birth, RangeCondition condition) {
            return field(match(founded(birth, LocalDate.of(2024, 1, 1), "경기도", null, "소상공인"),
                    condition, null, null, null), "age");
        }

        @ParameterizedTest(name = "{0}생, 만 39세 이하 -> {1}")
        @CsvSource({"1987-01,SATISFIED", "1986-11,VIOLATED", "1986-12,UNKNOWN", "1987-12,SATISFIED"})
        @DisplayName("생일이 지났는지 모르는 달에만 판정을 미룬다")
        void 생일_달(String birth, ConditionVerdict expected) {
            assertThat(age(birth, max(39, true, "만 39세 이하")).verdict()).isEqualTo(expected);
        }

        @Test
        @DisplayName("'40세 미만'과 '39세 이하'는 같다")
        void 미만() {
            assertThat(age("1987-01", max(40, false, "만 40세 미만")).verdict())
                    .isEqualTo(ConditionVerdict.SATISFIED);
            assertThat(age("1986-11", max(40, false, "만 40세 미만")).verdict())
                    .isEqualTo(ConditionVerdict.VIOLATED);
        }

        @Test
        @DisplayName("나이가 모자라면 언제부터 되는지 알려준다. 생일을 모르므로 다음 달 1일이다")
        void 하한_미달() {
            ConditionResult result = age("1990-03", min(40, "만 40세 이상"));
            assertThat(result.verdict()).isEqualTo(ConditionVerdict.VIOLATED);
            assertThat(result.eligibleFrom()).isEqualTo(LocalDate.of(2030, 4, 1));
        }

        @Test
        @DisplayName("병역 연장이 있으면 6년까지는 단정하지 않는다. 그보다 많으면 불일치다")
        void 병역() {
            RangeCondition c = max(39, true, "만 39세 이하 (병역 이행 기간 연장)");
            assertThat(age("1984-08", c).unknownReason()).isEqualTo(UnknownReason.NEEDS_EXCEPTION_CHECK);
            assertThat(age("1975-08", c).verdict()).isEqualTo(ConditionVerdict.VIOLATED);
        }

        @Test
        @DisplayName("공고일 기준이면 한 살 차이는 단정하지 않는다")
        void 공고일_기준() {
            RangeCondition c = max(39, true, "공고일 기준 만 39세 이하");
            assertThat(age("1986-11", c).unknownReason()).isEqualTo(UnknownReason.NEEDS_EXCEPTION_CHECK);
            assertThat(age("1984-08", c).verdict()).isEqualTo(ConditionVerdict.VIOLATED);
        }

        @Test
        @DisplayName("생년월을 안 적으면 입력을 요청한다")
        void 미입력() {
            assertThat(age(null, max(39, true, "만 39세 이하")).unknownReason())
                    .isEqualTo(UnknownReason.PROFILE_MISSING);
        }

        @Test
        @DisplayName("나이를 뽑기 전 행은 원문에 나이 문구가 없다고 확인됐을 때만 조건 없음이다")
        void 미추출() {
            FounderProfile p = founded("1990-01", LocalDate.of(2024, 1, 1), "경기도", null, "소상공인");
            ProgramEligibility row = ProgramEligibility.succeeded(1L, """
                    {"businessTypes":{"status":"SPECIFIED","values":["소상공인"],"evidence":"근거"}}""",
                    "v5", "test", 0, 0, List.of(), List.of());

            assertThat(matcher.match(row, p, TODAY).verdict()).isEqualTo(EligibilityVerdict.NEEDS_REVIEW);
            row.markAgeMentioned(true);
            assertThat(matcher.match(row, p, TODAY).verdict()).isEqualTo(EligibilityVerdict.NEEDS_REVIEW);
            row.markAgeMentioned(false);
            assertThat(matcher.match(row, p, TODAY).verdict()).isEqualTo(EligibilityVerdict.ELIGIBLE);
        }
    }

    // ── 예비창업자 ───────────────────────────────────────────────────────

    @Nested
    class 예비창업자 {

        private final RangeCondition within7 = max(7, true, "창업 7년 이내");

        @Test
        @DisplayName("예비창업자를 받는 공고면 업력 조건은 해당 없음이고 적격이다")
        void 허용() {
            MatchResult result = match(pre("1999-05"), NO_RANGE, within7, null, list("예비창업자", "창업기업"));
            assertThat(field(result, "businessAge").unknownReason()).isEqualTo(UnknownReason.NOT_APPLICABLE);
            assertThat(result.verdict()).isEqualTo(EligibilityVerdict.ELIGIBLE);
        }

        @Test
        @DisplayName("유형이 명시됐고 예비창업자가 없으면 유형 불일치다")
        void 불허() {
            MatchResult result = match(pre("1999-05"), NO_RANGE, within7, null, list("소상공인"));
            assertThat(field(result, "businessTypes").verdict()).isEqualTo(ConditionVerdict.VIOLATED);
            assertThat(result.verdict()).isEqualTo(EligibilityVerdict.INELIGIBLE);
        }

        @Test
        @DisplayName("유형이 없으면 업력을 비교할 수 없어 확인필요다")
        void 유형_미상() {
            MatchResult result = match(pre("1999-05"), NO_RANGE, within7, list("경기도"), null);
            assertThat(field(result, "businessAge").unknownReason()).isEqualTo(UnknownReason.NOT_FOUNDED_YET);
            assertThat(result.verdict()).isEqualTo(EligibilityVerdict.NEEDS_REVIEW);
        }

        @Test
        @DisplayName("창업 전으로 바꾸면 화면에 남은 창업일·매출은 쓰지 않는다")
        void 남은_값() {
            FounderProfile p = new FounderProfile(null, FounderStage.PRE_FOUNDER, LocalDate.of(2020, 1, 1),
                    RevenueBand.UNDER_3, 3, null, null, null, Set.of("소상공인"));
            assertThat(p.foundedOn()).isNull();
            assertThat(p.revenueBand()).isNull();
            assertThat(p.businessTypes()).containsExactly("예비창업자");
        }
    }

    // ── 업력 경계 ────────────────────────────────────────────────────────

    @ParameterizedTest(name = "{0} 창업, 이내={1} -> {2}")
    @CsvSource({
            "2019-12-25,true,SATISFIED",   // 오늘이 꼭 7년째
            "2019-12-25,false,VIOLATED",   // 7년 미만이면 오늘부터 안 된다
            "2019-12-24,true,VIOLATED",
            "2019-12-26,false,SATISFIED"})
    @DisplayName("업력 경계는 날짜로 비교한다")
    void 업력_경계(LocalDate foundedOn, boolean inclusive, ConditionVerdict expected) {
        MatchResult result = match(founded(null, foundedOn, null, null, "소상공인"),
                NO_RANGE, max(7, inclusive, "창업 7년"), null, null);
        assertThat(field(result, "businessAge").verdict()).isEqualTo(expected);
    }

    @Test
    @DisplayName("업력 초과라도 예외 문구가 있으면 단정하지 않는다")
    void 업력_예외() {
        MatchResult result = match(founded(null, LocalDate.of(2017, 1, 1), null, null, "소상공인"), NO_RANGE,
                max(7, true, "창업 7년 이내. 벤처기업은 7년을 초과하여도 가능"), null, null);
        assertThat(field(result, "businessAge").unknownReason())
                .isEqualTo(UnknownReason.NEEDS_EXCEPTION_CHECK);
    }

    // ── 지역 ─────────────────────────────────────────────────────────────

    @ParameterizedTest(name = "[{0}] vs {1} {2} -> {3}")
    @CsvSource(nullValues = "-", value = {
            "경기도 용인시,경기도,용인시,SATISFIED",
            "용인시,경기도,용인,SATISFIED",
            "용인시,경기도,용인시 수지구,SATISFIED",
            "용인시,경기도,-,UNKNOWN",
            "안산시,광주광역시,-,VIOLATED",
            "고성군,경상남도,고성군,SATISFIED",
            "용인시,경기도,성남시,VIOLATED",
            "광주 서구,대구광역시,서구,VIOLATED",
            "서구,대구광역시,서구,UNKNOWN",
            "광주시,경기도,광주시,UNKNOWN",
            "광주시,광주광역시,-,SATISFIED",
            "부산진구,부산광역시,부산진구,SATISFIED",
            "비수도권,강원특별자치도,춘천시,SATISFIED",
            "비수도권,경기도,용인시,VIOLATED",
            "경기도;성남시,경기도,용인시,UNKNOWN",
            "경기도;성남시,경기도,성남시,SATISFIED",
            "서울;성남시,서울특별시,-,SATISFIED",
            "부산;알수없는곳,경기도,용인시,UNKNOWN"})
    @DisplayName("지역 비교")
    void 지역(String required, String province, String city, ConditionVerdict expected) {
        MatchResult result = match(founded(null, null, province, city, "소상공인"),
                NO_RANGE, null, list(required.split(";")), null);
        assertThat(field(result, "regions").verdict()).isEqualTo(expected);
    }

    // ── 사업자 유형 ──────────────────────────────────────────────────────

    @ParameterizedTest(name = "[{0}] vs {1} -> {2}")
    @CsvSource({
            "중소기업,소상공인,SATISFIED",
            "소상공인,중소기업,VIOLATED",
            "중견기업,소상공인,VIOLATED",
            "법인,소상공인,UNKNOWN",                // 형태를 묻지 않았다
            "법인,소상공인;개인사업자,VIOLATED",
            "벤처기업,소상공인,UNKNOWN",            // 인증 여부를 모른다
            "창업기업,소상공인,SATISFIED",          // 2024년 창업 -> 서버가 창업기업을 더한다
            "창업기업;창업예정자,법인사업자,SATISFIED",
            "(예비)창업기업,소상공인,SATISFIED",
            "예비창업자,소상공인,VIOLATED",
            "기술창업기반 예비창업자,소상공인,VIOLATED",
            "기술창업기반 창업기업,소상공인,UNKNOWN",
            "대기업;여행사,소상공인,UNKNOWN",       // 해석 못 한 값이 남았다
            "대학;공공기관,소상공인,VIOLATED"})
    @DisplayName("사업자 유형 비교")
    void 유형(String required, String mine, ConditionVerdict expected) {
        MatchResult result = match(
                founded(null, LocalDate.of(2024, 1, 1), null, null, mine.split(";")),
                NO_RANGE, null, null, list(required.split(";")));
        assertThat(field(result, "businessTypes").verdict()).isEqualTo(expected);
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "국세·지방세 체납이 없을 것,ELIGIBLE",
            "휴·폐업 중인 기업은 신청할 수 없음,ELIGIBLE",
            "동일 사업 중복 수혜 제한,ELIGIBLE",
            "장애인등록증을 발급받은 자일 것,NEEDS_REVIEW",
            "벤처기업 인증을 보유할 것,NEEDS_REVIEW"})
    @DisplayName("갖춰야 하는 자격이 남아 있으면 적격이라고 하지 않는다")
    void 기타_요건(String summary, EligibilityVerdict expected) {
        var extraction = new EligibilityExtraction(null, null, null, null, null, list("소상공인"),
                List.of(new OtherRequirement(summary, "근거")), NO_RANGE);
        assertThat(match(founded(null, null, null, null, "소상공인"), extraction).verdict()).isEqualTo(expected);
    }

    @Test
    @DisplayName("근거 없는 '제한 없음'은 조건 없음으로 읽고, 근거 없는 조건은 믿지 않는다")
    void 근거_없음() {
        var none = new EligibilityExtraction(null, null, null,
                new ListCondition(ConditionStatus.NOT_REQUIRED, List.of(), null), null, list("소상공인"),
                List.of(), NO_RANGE);
        ProgramEligibility row = ProgramEligibility.succeeded(1L, mapper.writeValueAsString(none),
                "t", "t", 0, 0, List.of("regions"), List.of());
        MatchResult result = matcher.match(row, founded(null, null, null, null, "소상공인"), TODAY);
        assertThat(field(result, "regions").unknownReason()).isEqualTo(UnknownReason.NOT_STATED);
        assertThat(result.verdict()).isEqualTo(EligibilityVerdict.ELIGIBLE);
    }

    @Test
    @DisplayName("빈 프로필은 어떤 조건에서도 부적격이 되지 않는다")
    void 빈_프로필() {
        FounderProfile empty = new FounderProfile(null, null, null, null, null, null, null, null, null);
        MatchResult result = match(empty, max(39, true, "만 39세 이하"), max(7, true, "7년"),
                list("용인시"), list("소상공인", "예비창업자"));
        assertThat(result.violated()).isEmpty();
        assertThat(result.verdict()).isEqualTo(EligibilityVerdict.NEEDS_REVIEW);
    }
}
