package com.fundcompass.matching.dto;

import com.fundcompass.matching.domain.CheckItem;
import com.fundcompass.matching.domain.ConditionResult;
import com.fundcompass.matching.domain.EligibilityVerdict;
import com.fundcompass.matching.domain.MatchResult;
import com.fundcompass.program.domain.ExtractionMethod;
import com.fundcompass.program.domain.Program;
import com.fundcompass.program.domain.ProgramEligibility;
import com.fundcompass.program.domain.ProgramSource;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * 공고 하나의 매칭 결과. 판정({@link MatchResult})에 사용자가 알아야 할 공고 정보를 붙인다.
 *
 * <p>{@code conditions}가 기획서 §4의 <b>"조건별 충족 여부 체크리스트"</b>이고 화면의 주인공이다.
 * 판정 배지({@code verdict}) 하나만 보여주면 안 된다 — 실측상 대부분이
 * {@code NEEDS_REVIEW}로 떨어지므로 배지만으로는 정보가 없다.
 *
 * @param eligibleFrom  F10 — 시간이 지나면 신청 가능해지는 시점. 아니면 {@code null}
 * @param actionable    사용자가 입력해서 해소할 수 있는 미상. "매출을 입력하면 정확해집니다"
 * @param judgedCount   판정에 실제로 쓰인 조건 수(0~7). 근거가 얼마나 충실한지
 * @param checkItems    신청 전 직접 확인할 기타 자격요건. 판정에 영향을 주지 않는다
 * @param relevance     F6 — 니즈 문장과의 코사인 유사도. 니즈가 없거나 랭킹을 못 했으면 {@code null}.
 *                      순서에만 쓰이고 판정에는 영향을 주지 않는다
 * @param source        공고를 받아온 곳
 * @param lastVerifiedAt 출처에서 마지막으로 확인한 시각
 * @param method        조건을 얻은 방법. 공고문 인용과 출처 등록 정보를 화면에서 구분한다
 */
public record ProgramMatch(
        Long programId,
        String name,
        String institution,
        String detailUrl,
        LocalDate applyEndDate,
        Integer daysLeft,
        boolean closed,
        EligibilityVerdict verdict,
        int judgedCount,
        List<ConditionResult> conditions,
        List<ConditionResult> actionable,
        LocalDate eligibleFrom,
        List<CheckItem> checkItems,
        Double relevance,
        ProgramSource source,
        LocalDateTime lastVerifiedAt,
        ExtractionMethod method
) {

    public static ProgramMatch of(Program program, ProgramEligibility row, MatchResult result, LocalDate asOf) {
        return new ProgramMatch(
                program.getId(),
                program.getName(),
                program.getSupervisingInstitution(),
                program.getDetailUrl(),
                program.getApplyEndDate(),
                daysLeft(program.getApplyEndDate(), asOf),
                program.isClosed(asOf),
                result.verdict(),
                result.judgedCount(),
                result.conditions(),
                result.actionable(),
                result.eligibleFrom().orElse(null),
                result.checkItems(),
                null,
                program.getSource(),
                program.getLastSeenAt() != null ? program.getLastSeenAt() : program.getUpdatedAt(),
                row.getMethod());
    }

    /** 랭킹 결과를 붙인 사본. 판정 관련 필드는 그대로다 */
    public ProgramMatch withRelevance(Double relevance) {
        return new ProgramMatch(programId, name, institution, detailUrl, applyEndDate, daysLeft,
                closed, verdict, judgedCount, conditions, actionable, eligibleFrom, checkItems,
                relevance, source, lastVerifiedAt, method);
    }

    /** 마감까지 남은 일수. 기한이 없으면 {@code null} — 상시모집이거나 공고에 기한이 없다 */
    private static Integer daysLeft(LocalDate endDate, LocalDate asOf) {
        return endDate == null ? null : (int) ChronoUnit.DAYS.between(asOf, endDate);
    }
}
