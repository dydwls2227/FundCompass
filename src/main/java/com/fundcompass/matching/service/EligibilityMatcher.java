package com.fundcompass.matching.service;

import com.fundcompass.matching.domain.CheckItem;
import com.fundcompass.matching.domain.ConditionResult;
import com.fundcompass.matching.domain.ConditionVerdict;
import com.fundcompass.matching.domain.FounderProfile;
import com.fundcompass.matching.domain.FounderStage;
import com.fundcompass.matching.domain.MatchResult;
import com.fundcompass.matching.domain.RevenueBand;
import com.fundcompass.matching.domain.UnknownReason;
import com.fundcompass.program.domain.ConditionStatus;
import com.fundcompass.program.domain.ExtractionMethod;
import com.fundcompass.program.domain.ProgramEligibility;
import com.fundcompass.program.infra.dto.EligibilityExtraction;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 프로필 × 공고 자격요건 → 적격 판정. 기획서 F4, 서비스의 심장이다.
 *
 * <p><b>판정은 전부 자바 코드가 한다.</b> 기획서 핵심 원칙 —
 * *"LLM은 무엇을 추천할지 결정하지 않는다. 룰 엔진이 결정하고, LLM은 설명한다"* —
 * 이므로 이 클래스는 LLM을 호출하지 않는다. 판정 근거가 코드로 추적·재현 가능하다.
 *
 * <p>입력은 F2가 뽑아 저장한 {@code extraction}(JSONB)이고, 신뢰할 수 없는 필드는
 * {@code unverified_fields}로 걸러 들어온다.
 */
@Service
@RequiredArgsConstructor
public class EligibilityMatcher {

    /** 같은 입력에 다른 판정이 나올 만큼 규칙을 고치면 올린다. 결과에 함께 실어 재현할 수 있게 한다 */
    public static final String RULE_VERSION = "r2";

    /** 병역 의무를 마친 사람에게 나이 상한을 늘려 준다는 문구 */
    private static final Pattern MILITARY = Pattern.compile("병역|군\\s*복무|의무\\s*복무|제대");
    /** 병역으로 늘어날 수 있는 최대 햇수 */
    private static final int MILITARY_YEARS = 6;
    /** 판정일이 아니라 공고가 정한 날을 기준으로 센다는 문구 */
    private static final Pattern NOTICE_DATE = Pattern.compile("공고일|접수일|마감일|기준일|신청일|공고문");
    /** 업력 상한을 넘어도 받아 준다는 문구 */
    private static final Pattern AGE_EXCEPTION = Pattern.compile("초과하여도|초과해도|예외|신산업");

    /**
     * "체납이 없을 것", "휴폐업 중이면 신청할 수 없음"처럼 대부분의 신청자가 걸리지 않는 배제 조건.
     * 이 모양이 아니면 "장애인 등록자일 것"처럼 갖춰야만 하는 자격이다
     */
    private static final Pattern EXCLUSION = Pattern.compile(
            "없(음|을 것|어야|는 자|는 기업)|않(음|을 것|아야|은 자|은 기업)|아닐 것|아니(어야|할 것)|제외|제한|불가|금지");

    private static final Pattern PRE_FOUNDER_ONLY = Pattern.compile("^(예비\\s*창업|창업\\s*예정)");

    private static final Set<UnknownReason> UNSTATED =
            Set.of(UnknownReason.NOT_STATED, UnknownReason.NOT_EXTRACTED);

    private final ObjectMapper objectMapper;
    private final RegionNormalizer regionNormalizer;
    private final BusinessTypeTaxonomy businessTypeTaxonomy;

    public MatchResult match(ProgramEligibility row, FounderProfile profile, LocalDate asOf) {
        EligibilityExtraction e =
                objectMapper.readValue(row.getExtraction(), EligibilityExtraction.class);
        Set<String> untrusted = Set.copyOf(row.unverifiedFieldList());

        ConditionResult type = businessType(e.businessTypes(), profile, asOf, untrusted);

        List<ConditionResult> results = new ArrayList<>();
        results.add(age(e, row.getAgeMentioned(), profile, asOf, untrusted));
        results.add(notForPreFounder("businessAge", "업력", profile, type,
                businessAge(e.businessAge(), profile, asOf, untrusted)));
        results.add(notForPreFounder("annualRevenue", "매출", profile, type,
                revenue(e.annualRevenue(), profile, untrusted)));
        results.add(notForPreFounder("employeeCount", "고용", profile, type,
                employees(e.employeeCount(), profile, untrusted)));
        results.add(region(e.regions(), profile, untrusted));
        results.add(industry(e.industries(), profile, untrusted));
        results.add(type);

        if (row.getMethod() == ExtractionMethod.API_FIELD) {
            results.replaceAll(result -> fromApiField(result, row.invalidFieldList()));
        }
        return MatchResult.of(row.getProgramId(), results,
                checkItems(e, row.unverifiedOtherIndexSet(), profile));
    }

    /**
     * 출처 API가 주지 않는 조건은 "공고에 없음"이 아니다. 본문에 글로 적혀 있을 수 있으므로
     * 적격을 막고 원문 확인을 안내한다. 값이 비정상인 필드도 같다.
     */
    private ConditionResult fromApiField(ConditionResult result, List<String> invalidFields) {
        if (result.verdict() != ConditionVerdict.UNKNOWN || !UNSTATED.contains(result.unknownReason())) {
            return result;
        }
        return ConditionResult.unknown(result.field(), result.label(),
                invalidFields.contains(result.field())
                        ? UnknownReason.SOURCE_INVALID : UnknownReason.NOT_EXTRACTED,
                null, null, null);
    }

    // ── 신청 전 확인 사항 (판정하지 않음) ──────────────────────────────────

    /**
     * 판정 필드 밖의 자격요건을 체크리스트로 옮긴다. <b>판정 로직을 거치지 않는다.</b>
     * 근거 대조에 실패한 항목은 버린다 — 원문에 없는 요건을 안내하면 안 된다.
     */
    private List<CheckItem> checkItems(EligibilityExtraction e, Set<Integer> untrustedIndexes,
                                       FounderProfile profile) {
        List<EligibilityExtraction.OtherRequirement> others = e.otherRequirementsOrEmpty();
        List<CheckItem> items = new ArrayList<>();
        for (int i = 0; i < others.size(); i++) {
            EligibilityExtraction.OtherRequirement other = others.get(i);
            if (untrustedIndexes.contains(i) || other == null
                    || other.summary() == null || other.summary().isBlank()) {
                continue;
            }
            String summary = other.summary().trim();
            // "예비창업자는 2년 이상 거주할 것"은 이미 창업한 사람에게 해당하지 않는다
            boolean forOthers = profile.founderStage() == FounderStage.FOUNDED
                    && PRE_FOUNDER_ONLY.matcher(summary).find();
            items.add(new CheckItem(summary, other.evidence(),
                    !forOthers && !EXCLUSION.matcher(summary).find()));
        }
        return items;
    }

    // ── 나이 ─────────────────────────────────────────────────────────────

    /**
     * 대표자 만 나이. 생일의 일(日)을 받지 않으므로 생일 달에는 두 나이가 모두 가능하다.
     * 두 나이의 결과가 같으면 판정하고 다르면 단정하지 않는다.
     */
    private ConditionResult age(EligibilityExtraction e, Boolean ageMentioned, FounderProfile profile,
                                LocalDate asOf, Set<String> untrusted) {
        String field = "age";
        String label = "나이";
        EligibilityExtraction.RangeCondition c = e.age();
        if (c == null) {
            return ageNotExtracted(ageMentioned, field, label);
        }
        ConditionResult skip = skipIfUnusable(field, label, c, untrusted, statusOf(c));
        if (skip != null) {
            return skip;
        }
        String requirement = "만 " + describeRange(c, "세");
        YearMonth birth = profile.birthYearMonth();
        if (birth == null) {
            return ConditionResult.unknown(field, label, UnknownReason.PROFILE_MISSING,
                    requirement, null, c.evidence());
        }
        int afterBirthday = asOf.getYear() - birth.getYear();
        boolean birthMonth = asOf.getMonthValue() == birth.getMonthValue();
        int oldest = asOf.getMonthValue() >= birth.getMonthValue() ? afterBirthday : afterBirthday - 1;
        int youngest = birthMonth ? oldest - 1 : oldest;
        String actual = birthMonth ? "만 " + youngest + "~" + oldest + "세" : "만 " + oldest + "세";

        boolean oldestFits = inRange(oldest, c);
        boolean youngestFits = inRange(youngest, c);
        if (oldestFits && youngestFits) {
            return ConditionResult.satisfied(field, label, requirement, actual, c.evidence());
        }
        if (oldestFits || youngestFits) {
            return ConditionResult.unknown(field, label, UnknownReason.NEEDS_EXCEPTION_CHECK,
                    requirement, actual, c.evidence());
        }
        if (c.min() != null && below(oldest, c.min(), c.minInclusive())) {
            int required = (int) Math.floor(c.min()) + (c.minInclusive() ? 0 : 1);
            // 생일을 모르므로 확실히 지난 다음 달 1일로 안내한다
            LocalDate from = birth.plusYears(required).plusMonths(1).atDay(1);
            return ConditionResult.violatedUntil(field, label, requirement, actual, c.evidence(), from);
        }
        double over = youngest - c.max();
        if ((over <= MILITARY_YEARS && MILITARY.matcher(allText(e)).find())
                || (over <= 1 && mentions(NOTICE_DATE, c.evidence()))) {
            return ConditionResult.unknown(field, label, UnknownReason.NEEDS_EXCEPTION_CHECK,
                    requirement, actual, c.evidence());
        }
        return ConditionResult.violated(field, label, requirement, actual, c.evidence());
    }

    /**
     * 나이를 따로 뽑기 전(v6 이하)에 저장된 행.
     *
     * <p>원문을 훑어 나이 문구가 없다고 확인된 공고({@code ageMentioned = false})만 조건 없음으로 본다.
     * 아직 훑지 않았거나 나이 문구가 있는 공고는 다시 추출할 때까지 적격이라고 말하지 않는다.
     */
    private ConditionResult ageNotExtracted(Boolean ageMentioned, String field, String label) {
        return ConditionResult.unknown(field, label,
                Boolean.FALSE.equals(ageMentioned) ? UnknownReason.NOT_STATED : UnknownReason.NOT_EXTRACTED,
                null, null, null);
    }

    private boolean inRange(double value, EligibilityExtraction.RangeCondition c) {
        return (c.min() == null || !below(value, c.min(), c.minInclusive()))
                && (c.max() == null || !above(value, c.max(), c.maxInclusive()));
    }

    /** 추출 결과에 남아 있는 원문 인용과 기타 요건 전체 */
    private String allText(EligibilityExtraction e) {
        StringBuilder text = new StringBuilder();
        for (Object c : new Object[]{e.age(), e.businessAge(), e.annualRevenue(), e.employeeCount(),
                e.regions(), e.industries(), e.businessTypes()}) {
            text.append(evidenceOf(c)).append('\n');
        }
        e.otherRequirementsOrEmpty().stream().filter(java.util.Objects::nonNull)
                .forEach(o -> text.append(o.summary()).append('\n').append(o.evidence()).append('\n'));
        return text.toString();
    }

    private static boolean mentions(Pattern pattern, String text) {
        return text != null && pattern.matcher(text).find();
    }

    // ── 예비창업자 ───────────────────────────────────────────────────────

    /**
     * 창업 전에는 업력·매출·고용이 없다. 그 조건을 어떻게 볼지는 <b>공고가 예비창업자를 받는지</b>가 정한다.
     *
     * <ul>
     *   <li>받는다고 밝힘 — 이 조건은 창업한 신청자에게 거는 것이다. 적용되지 않는다</li>
     *   <li>받지 않음 — 유형 조건에서 이미 불일치로 나온다. 여기서는 판정하지 않는다</li>
     *   <li>알 수 없음 — 비교할 값이 없으므로 확인필요로 둔다</li>
     * </ul>
     */
    private ConditionResult notForPreFounder(String field, String label, FounderProfile profile,
                                             ConditionResult type, ConditionResult result) {
        boolean stated = result.verdict() != ConditionVerdict.UNKNOWN
                || result.unknownReason() == UnknownReason.PROFILE_MISSING;
        if (!profile.isPreFounder() || !stated || "제한 없음".equals(result.requirement())) {
            return result;
        }
        UnknownReason reason = type.verdict() == ConditionVerdict.SATISFIED
                ? UnknownReason.NOT_APPLICABLE : UnknownReason.NOT_FOUNDED_YET;
        return ConditionResult.unknown(field, label, reason,
                result.requirement(), "창업 전", result.evidence());
    }

    // ── 업력 ─────────────────────────────────────────────────────────────

    private ConditionResult businessAge(EligibilityExtraction.RangeCondition c,
                                        FounderProfile profile, LocalDate asOf,
                                        Set<String> untrusted) {
        String field = "businessAge";
        String label = "업력";
        ConditionResult skip = skipIfUnusable(field, label, c, untrusted, statusOf(c));
        if (skip != null) {
            return skip;
        }
        Double years = profile.businessAgeYears(asOf);
        if (years == null) {
            return ConditionResult.unknown(field, label, UnknownReason.PROFILE_MISSING,
                    describeRange(c, "년"), null, c.evidence());
        }
        String actual = String.format("%.1f년", years);

        // 년수를 소수로 바꿔 비교하면 윤년 때문에 경계 날짜가 하루 어긋난다. 날짜끼리 비교한다.
        // 하한 미달은 시간이 지나면 해소되므로 언제부터 되는지 함께 알린다
        if (c.min() != null) {
            LocalDate from = profile.foundedPlusYears(c.min()).plusDays(c.minInclusive() ? 0 : 1);
            if (asOf.isBefore(from)) {
                return ConditionResult.violatedUntil(field, label,
                        describeRange(c, "년"), actual, c.evidence(), from);
            }
        }
        if (c.max() != null) {
            LocalDate last = profile.foundedPlusYears(c.max()).minusDays(c.maxInclusive() ? 0 : 1);
            if (asOf.isAfter(last)) {
                boolean countedFromNotice = !asOf.isAfter(last.plusYears(1))
                        && mentions(NOTICE_DATE, c.evidence());
                if (countedFromNotice || mentions(AGE_EXCEPTION, c.evidence())) {
                    return ConditionResult.unknown(field, label, UnknownReason.NEEDS_EXCEPTION_CHECK,
                            describeRange(c, "년"), actual, c.evidence());
                }
                return ConditionResult.violated(field, label,
                        describeRange(c, "년"), actual, c.evidence());
            }
        }
        return ConditionResult.satisfied(field, label, describeRange(c, "년"), actual, c.evidence());
    }

    // ── 매출 (구간 판정) ─────────────────────────────────────────────────

    private ConditionResult revenue(EligibilityExtraction.RangeCondition c,
                                    FounderProfile profile, Set<String> untrusted) {
        String field = "annualRevenue";
        String label = "매출";
        ConditionResult skip = skipIfUnusable(field, label, c, untrusted, statusOf(c));
        if (skip != null) {
            return skip;
        }
        RevenueBand band = profile.revenueBand();
        if (band == null) {
            return ConditionResult.unknown(field, label, UnknownReason.PROFILE_MISSING,
                    describeRange(c, "억원"), null, c.evidence());
        }
        String requirement = describeRange(c, "억원");

        // 구간 전체가 조건 밖이면 위반, 전체가 안이면 충족, 걸치면 판정 보류.
        // 구간으로 받은 대가다(F13) — 정확한 금액이면 이 분기가 없다
        boolean wholeBandFails =
                (c.max() != null && above(band.lower(), c.max(), c.maxInclusive()))
                        || (c.min() != null && band.upper() != null
                        && below(band.upper(), c.min(), c.minInclusive()));
        if (wholeBandFails) {
            return ConditionResult.violated(field, label, requirement, band.label(), c.evidence());
        }
        boolean wholeBandPasses =
                (c.max() == null || (band.upper() != null && !above(band.upper(), c.max(), true)))
                        && (c.min() == null || !below(band.lower(), c.min(), c.minInclusive()));
        if (wholeBandPasses) {
            return ConditionResult.satisfied(field, label, requirement, band.label(), c.evidence());
        }
        return ConditionResult.unknown(field, label, UnknownReason.BAND_STRADDLES_BOUNDARY,
                requirement, band.label(), c.evidence());
    }

    // ── 고용 ─────────────────────────────────────────────────────────────

    private ConditionResult employees(EligibilityExtraction.RangeCondition c,
                                      FounderProfile profile, Set<String> untrusted) {
        String field = "employeeCount";
        String label = "고용";
        ConditionResult skip = skipIfUnusable(field, label, c, untrusted, statusOf(c));
        if (skip != null) {
            return skip;
        }
        Integer count = profile.employeeCount();
        if (count == null) {
            return ConditionResult.unknown(field, label, UnknownReason.PROFILE_MISSING,
                    describeRange(c, "명"), null, c.evidence());
        }
        String actual = count + "명";
        if ((c.min() != null && below(count, c.min(), c.minInclusive()))
                || (c.max() != null && above(count, c.max(), c.maxInclusive()))) {
            return ConditionResult.violated(field, label,
                    describeRange(c, "명"), actual, c.evidence());
        }
        return ConditionResult.satisfied(field, label, describeRange(c, "명"), actual, c.evidence());
    }

    // ── 지역 ─────────────────────────────────────────────────────────────

    private ConditionResult region(EligibilityExtraction.ListCondition c,
                                   FounderProfile profile, Set<String> untrusted) {
        String field = "regions";
        String label = "지역";
        ConditionResult skip = skipIfUnusable(field, label, c, untrusted, statusOf(c));
        if (skip != null) {
            return skip;
        }
        String requirement = String.join(", ", c.values());
        String actual = join(profile.province(), profile.city());

        if (profile.province() == null && profile.city() == null) {
            return ConditionResult.unknown(field, label, UnknownReason.PROFILE_MISSING,
                    requirement, null, c.evidence());
        }
        String myProvince = regionNormalizer.normalize(profile.province()).value();
        List<RegionNormalizer.Region> regions =
                c.values().stream().map(regionNormalizer::normalize).toList();
        UnknownReason undecided = null;
        for (RegionNormalizer.Region r : regions) {
            switch (r.kind()) {
                case NATIONWIDE -> {
                    return ConditionResult.satisfied(field, label, requirement, actual, c.evidence());
                }
                case PROVINCE -> {
                    if ("경기도".equals(myProvince) && c.values().contains("광주시")) {
                        // "광주시"는 광주광역시일 수도, 경기도 광주시일 수도 있다
                        undecided = UnknownReason.NOT_NORMALIZABLE;
                    } else if (myProvince == null) {
                        undecided = UnknownReason.PROFILE_MISSING;
                    } else if (r.provinces().contains(myProvince)) {
                        // ["경기도", "성남시"]는 경기도 전체인지 성남시만인지 알 수 없다.
                        // 같은 시도의 시군구가 함께 적혀 있으면 단정하지 않는다
                        if (regions.stream().anyMatch(other -> other.kind() == RegionNormalizer.Kind.CITY
                                && other.provinces().contains(myProvince))) {
                            undecided = UnknownReason.NOT_NORMALIZABLE;
                        } else {
                            return ConditionResult.satisfied(field, label,
                                    requirement, actual, c.evidence());
                        }
                    }
                }
                case CITY -> {
                    if (myProvince != null && !r.provinces().isEmpty()
                            && !r.provinces().contains(myProvince)) {
                        continue;                       // 시도부터 다르다
                    }
                    if (profile.city() == null) {
                        // 시군구를 안 적었을 뿐이다. 불일치로 보면 틀린 부적격이 된다
                        undecided = undecided == null ? UnknownReason.PROFILE_MISSING : undecided;
                        continue;
                    }
                    switch (sameCity(r.value(), profile.city())) {
                        case SAME -> {
                            return ConditionResult.satisfied(field, label,
                                    requirement, actual, c.evidence());
                        }
                        case PROFILE_IS_WIDER -> undecided = UnknownReason.PROFILE_MISSING;
                        case DIFFERENT -> { }
                    }
                }
                case PARTIAL_PROVINCE -> {
                    if (myProvince == null || r.provinces().contains(myProvince)) {
                        undecided = UnknownReason.NOT_NORMALIZABLE;
                    }
                }
                // 해석 못 한 지역이 남아 있으면 나머지가 다 달라도 "대상이 아니다"라고 할 수 없다
                case UNRESOLVED -> undecided = UnknownReason.NOT_NORMALIZABLE;
            }
        }
        if (undecided != null) {
            return ConditionResult.unknown(field, label, undecided,
                    requirement, actual, c.evidence());
        }
        return ConditionResult.violated(field, label, requirement, actual, c.evidence());
    }

    private enum CityMatch { SAME, PROFILE_IS_WIDER, DIFFERENT }

    /** 사용자는 "용인", "용인시", "용인시 수지구"처럼 제각각 적는다 */
    private CityMatch sameCity(String required, String profileCity) {
        RegionNormalizer.Region mine = regionNormalizer.normalize(profileCity);
        String city = mine.kind() == RegionNormalizer.Kind.CITY
                ? mine.value() : profileCity.replaceAll("\\s", "");
        if (city.equals(required) || city.startsWith(required)
                || (required.length() == city.length() + 1 && required.startsWith(city))) {
            return CityMatch.SAME;
        }
        return required.startsWith(city) ? CityMatch.PROFILE_IS_WIDER : CityMatch.DIFFERENT;
    }

    // ── 업종 (정규화 미구현) ─────────────────────────────────────────────

    private ConditionResult industry(EligibilityExtraction.ListCondition c,
                                     FounderProfile profile, Set<String> untrusted) {
        String field = "industries";
        String label = "업종";
        ConditionResult skip = skipIfUnusable(field, label, c, untrusted, statusOf(c));
        if (skip != null) {
            return skip;
        }
        // KSIC 코드 체계가 없어 아직 판정하지 않는다. 억지로 문자열을 비교하면
        // "제조업" 요건에 "금속가공제품 제조업" 프로필이 미충족으로 떨어져 틀린 부적격이 나온다
        return ConditionResult.unknown(field, label, UnknownReason.NOT_NORMALIZABLE,
                String.join(", ", c.values()), profile.industryName(), c.evidence());
    }

    // ── 사업자 유형 ──────────────────────────────────────────────────────

    private ConditionResult businessType(EligibilityExtraction.ListCondition c,
                                         FounderProfile profile, LocalDate asOf,
                                         Set<String> untrusted) {
        String field = "businessTypes";
        String label = "사업자 유형";
        ConditionResult skip = skipIfUnusable(field, label, c, untrusted, statusOf(c));
        if (skip != null) {
            return skip;
        }
        String requirement = String.join(", ", c.values());
        Set<String> types = profile.effectiveTypes(asOf);
        String actual = types.isEmpty() ? null : String.join(", ", types);
        return switch (businessTypeTaxonomy.match(c.values(), profile, asOf)) {
            case SATISFIED -> ConditionResult.satisfied(field, label,
                    requirement, actual, c.evidence());
            case NOT_SATISFIED -> ConditionResult.violated(field, label,
                    requirement, actual, c.evidence());
            case PROFILE_INCOMPLETE -> ConditionResult.unknown(field, label,
                    UnknownReason.PROFILE_MISSING, requirement, actual, c.evidence());
            case UNRESOLVED -> ConditionResult.unknown(field, label,
                    UnknownReason.NOT_NORMALIZABLE, requirement, actual, c.evidence());
        };
    }

    // ── 공통 ─────────────────────────────────────────────────────────────

    /**
     * 판정에 쓸 수 없는 조건을 걸러낸다. 걸리면 {@code ConditionResult}, 아니면 {@code null}.
     *
     * <p>순서가 중요하다. 근거 미신뢰를 먼저 보는 이유는, F2가 값을 뽑았더라도
     * 원문 대조에 실패했으면 그 값으로 판정해선 안 되기 때문이다 —
     * 근거 없는 부적격 판정은 이 서비스에서 가장 나쁜 오류다.
     */
    private ConditionResult skipIfUnusable(String field, String label, Object condition,
                                           Set<String> untrusted, ConditionStatus status) {
        if (status == ConditionStatus.NOT_REQUIRED
                && (evidenceOf(condition) == null || evidenceOf(condition).isBlank())) {
            // 근거 없는 "제한 없음"은 문서에서 조건을 못 찾았다는 말과 같다
            return ConditionResult.unknown(field, label, UnknownReason.NOT_STATED, null, null, null);
        }
        if (untrusted.contains(field)) {
            return ConditionResult.unknown(field, label, UnknownReason.EVIDENCE_UNTRUSTED,
                    null, null, null);
        }
        if (condition == null || status == null || status == ConditionStatus.UNKNOWN) {
            return ConditionResult.unknown(field, label, UnknownReason.NOT_STATED,
                    null, null, null);
        }
        if (status == ConditionStatus.NOT_REQUIRED) {
            // 공고가 "제한 없음"을 명시했다. 미상이 아니라 충족이다
            return ConditionResult.satisfied(field, label, "제한 없음", null, evidenceOf(condition));
        }
        return null;
    }

    private ConditionStatus statusOf(Object condition) {
        if (condition instanceof EligibilityExtraction.RangeCondition r) {
            return r.status();
        }
        if (condition instanceof EligibilityExtraction.ListCondition l) {
            return l.status();
        }
        return null;
    }

    private String evidenceOf(Object condition) {
        if (condition instanceof EligibilityExtraction.RangeCondition r) {
            return r.evidence();
        }
        if (condition instanceof EligibilityExtraction.ListCondition l) {
            return l.evidence();
        }
        return null;
    }

    /** {@code 이상}/{@code 초과}/{@code 이하}/{@code 미만}을 경계 포함 여부에 맞춰 문장으로 */
    private String describeRange(EligibilityExtraction.RangeCondition c, String unit) {
        StringBuilder text = new StringBuilder();
        if (c.min() != null) {
            text.append(trim(c.min())).append(unit)
                    .append(c.minInclusive() ? " 이상" : " 초과");
        }
        if (c.max() != null) {
            if (!text.isEmpty()) {
                text.append(" ~ ");
            }
            text.append(trim(c.max())).append(unit)
                    .append(c.maxInclusive() ? " 이하" : " 미만");
        }
        return text.isEmpty() ? "조건 명시 없음" : text.toString();
    }

    private boolean below(double value, double min, boolean inclusive) {
        return inclusive ? value < min : value <= min;
    }

    private boolean above(double value, double max, boolean inclusive) {
        return inclusive ? value > max : value >= max;
    }

    private String trim(double value) {
        return value == Math.floor(value)
                ? String.valueOf((long) value) : String.valueOf(value);
    }

    private String join(String a, String b) {
        if (a == null) {
            return b;
        }
        return b == null ? a : a + " " + b;
    }
}
