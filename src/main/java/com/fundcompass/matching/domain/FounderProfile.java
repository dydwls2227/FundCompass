package com.fundcompass.matching.domain;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 판정에 쓰는 창업자 프로필.
 *
 * <p><b>모든 필드가 선택 입력이다.</b> 비로그인으로 일부만 적어도 판정이 돌아가야 한다.
 * 빠진 값은 {@link UnknownReason#PROFILE_MISSING}이 되고 그 조건만 확인필요로 흘러간다.
 *
 * <p>업력은 년수가 아니라 <b>창업일</b>로, 나이는 숫자가 아니라 <b>생년월</b>로 받는다.
 * 그래야 "언제부터 신청할 수 있는지"를 계산할 수 있다. 생일의 '일'은 받지 않는다 —
 * 판정에 필요한 만큼만 받기 위해서이고, 대신 생일 달에는 단정하지 않는다.
 *
 * @param birthYearMonth 대표자 생년월
 * @param founderStage   창업 단계. 비어 있으면 다른 입력으로 추정한다
 * @param foundedOn      창업일. {@link FounderStage#FOUNDED}일 때만 의미가 있다
 * @param revenueBand    연매출 구간 (정확한 금액을 받지 않는다)
 * @param employeeCount  상시근로자 수
 * @param province       시도. 정식명·약칭 모두 허용
 * @param city           시군구
 * @param industryName   업종명. 현재 판정하지 않는다
 * @param businessTypes  사업자 유형. 소상공인이면서 개인사업자인 경우처럼 여러 개일 수 있다
 */
public record FounderProfile(
        YearMonth birthYearMonth,
        FounderStage founderStage,
        LocalDate foundedOn,
        RevenueBand revenueBand,
        Integer employeeCount,
        String province,
        String city,
        String industryName,
        Set<String> businessTypes
) {

    public static final String PRE_FOUNDER_TYPE = "예비창업자";
    public static final String STARTUP_TYPE = "창업기업";

    /** 이 서비스가 대상으로 삼는 초기 창업자의 범위. 공고를 거르는 기준이 아니다 */
    private static final int STARTUP_YEARS = 7;

    public FounderProfile {
        businessTypes = businessTypes == null ? Set.of()
                : java.util.Collections.unmodifiableSet(new LinkedHashSet<>(businessTypes));
        founderStage = founderStage != null ? founderStage : inferStage(foundedOn, businessTypes);
        if (founderStage == FounderStage.PRE_FOUNDER) {
            // 창업 전에는 존재할 수 없는 값이다. 화면에 남아 있던 값이 섞여 들어와도 판정에 쓰지 않는다
            foundedOn = null;
            revenueBand = null;
            employeeCount = null;
            businessTypes = Set.of(PRE_FOUNDER_TYPE);
        }
    }

    private static FounderStage inferStage(LocalDate foundedOn, Set<String> types) {
        if (foundedOn != null) {
            return FounderStage.FOUNDED;
        }
        if (types.contains(PRE_FOUNDER_TYPE)) {
            return FounderStage.PRE_FOUNDER;
        }
        // 소상공인·법인 등은 사업자등록이 있어야 붙는 이름이다
        return types.isEmpty() ? null : FounderStage.FOUNDED;
    }

    public boolean isPreFounder() {
        return founderStage == FounderStage.PRE_FOUNDER;
    }

    /** 기준일 시점의 업력(년, 소수). 화면 표시용이며 경계 비교에는 날짜를 쓴다 */
    public Double businessAgeYears(LocalDate asOf) {
        return foundedOn == null ? null : ChronoUnit.DAYS.between(foundedOn, asOf) / 365.25;
    }

    /** 창업한 지 {@code years}년이 되는 날 */
    public LocalDate foundedPlusYears(double years) {
        return foundedOn.plusMonths(Math.round(years * 12));
    }

    /**
     * 사용자가 고른 유형에 서버가 아는 사실을 더한 것.
     *
     * <p>업력 7년 이내면 {@code 창업기업}을 더한다. 공고마다 창업기업의 정의가 달라
     * 이것만으로 업력 조건까지 충족 처리하지는 않는다.
     */
    public Set<String> effectiveTypes(LocalDate asOf) {
        if (foundedOn == null || asOf.isAfter(foundedPlusYears(STARTUP_YEARS))) {
            return businessTypes;
        }
        Set<String> types = new LinkedHashSet<>(businessTypes);
        types.add(STARTUP_TYPE);
        return types;
    }
}
