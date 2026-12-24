package com.fundcompass.program.service;

import com.fundcompass.program.domain.ConditionStatus;
import com.fundcompass.program.infra.dto.EligibilityExtraction;

import java.util.ArrayList;
import java.util.List;

/**
 * 추출 결과의 조건 하나하나가 원문에 근거를 두고 있는지 확인한다.
 *
 * <p>어떤 문서가 오추출을 낼지 미리 맞히는 것(통합공고 블록리스트 등)은 표본이 적을 때
 * 과적합하기 쉽다. 대신 결과를 원문과 대조해 <b>사후에 걸러내면</b> 문서 종류와 무관하게 작동한다.
 *
 * <p>근거가 원문에 없는 조건은 "모델이 그렇게 말했다"는 것 외에 아무 것도 뒷받침하지 못한다.
 * F4가 그 값으로 부적격 판정을 내리면 자격이 되는 사업자에게 안 된다고 안내하게 된다.
 * 그런 필드는 판정에서 빼고 <b>확인필요</b>로 흘려보내는 것이 이 프로젝트의 원칙에 맞다.
 */
public final class EligibilityVerification {

    public enum Verdict {
        /** 근거가 원문에 연속으로 존재한다 */
        MATCHED,
        /**
         * 연속은 아니지만 조각 전부가 원문에 있다. PDF 표가 열이 뒤엉켜 추출되는 탓이며,
         * 모델이 표를 <b>올바르게</b> 읽은 경우다. 신뢰하되 F7 검수 대상으로 표시한다.
         */
        REORDERED,
        /** 조각이 짧게 끊긴다. 글자를 바꿔 적었다는 뜻이므로 신뢰 불가 */
        ALTERED,
        /** 근거가 너무 짧아 대조가 무의미하다 (예: "중소기업"). 판정 보류 */
        UNVERIFIABLE,
        /** SPECIFIED/NOT_REQUIRED인데 근거를 대지 않았다. 프롬프트 원칙 위반 */
        MISSING
    }

    public record FieldVerdict(String field, ConditionStatus status,
                               Verdict verdict, EvidenceVerifier.Result result) {}

    /** {@code otherRequirements}의 항목 하나에 대한 검증 결과. {@code index}는 목록 내 위치 */
    public record OtherVerdict(int index, EligibilityExtraction.OtherRequirement requirement,
                               Verdict verdict, EvidenceVerifier.Result result) {}

    /**
     * UNKNOWN이 아닌 조건만 검증한다. UNKNOWN은 애초에 판정하지 않았으므로 대조할 대상이 없다.
     */
    public static List<FieldVerdict> verify(EligibilityExtraction extraction, String source) {
        List<FieldVerdict> verdicts = new ArrayList<>();
        if (extraction == null) {
            return verdicts;
        }
        add(verdicts, "businessAge", extraction.businessAge(), source);
        add(verdicts, "annualRevenue", extraction.annualRevenue(), source);
        add(verdicts, "employeeCount", extraction.employeeCount(), source);
        add(verdicts, "regions", extraction.regions(), source);
        add(verdicts, "industries", extraction.industries(), source);
        add(verdicts, "businessTypes", extraction.businessTypes(), source);
        add(verdicts, "age", extraction.age(), source);
        return verdicts;
    }

    /**
     * 근거를 신뢰할 수 없어 F4가 판정에서 빼야 하는 필드 이름.
     *
     * <p>제외하는 것은 {@link Verdict#ALTERED}(글자를 바꿔 적음)와
     * {@link Verdict#MISSING}(근거 없음) 둘뿐이다.
     *
     * <p>{@link Verdict#REORDERED}는 제외하지 않는다. 조각 전부가 원문에 있고, PDF 표가
     * 뒤엉켜 추출되는 것은 우리 파서의 한계이지 모델의 잘못이 아니다. 실측에서 이것을
     * 환각으로 몰아 정확한 조건 4건을 버리고 있었다.
     *
     * <p>{@link Verdict#UNVERIFIABLE}도 제외하지 않는다. 짧아서 검증을 못 한 것이지
     * 틀렸다는 증거는 없다. 근거 없이 값을 버리는 것도 추측이다.
     */
    public static List<String> unmatchedFields(EligibilityExtraction extraction, String source) {
        return verify(extraction, source).stream()
                // 근거 없는 "제한 없음"은 문서에서 조건을 못 찾았다는 말과 같다. 판정기가 조건 없음으로 읽는다
                .filter(verdict -> !(verdict.status() == ConditionStatus.NOT_REQUIRED
                        && verdict.verdict() == Verdict.MISSING))
                .filter(verdict -> verdict.verdict() == Verdict.ALTERED
                        || verdict.verdict() == Verdict.MISSING)
                .map(FieldVerdict::field)
                .toList();
    }

    /**
     * 판정 필드 밖의 자격요건({@code otherRequirements})을 항목별로 검증한다.
     *
     * <p>이 항목들은 <b>판정에 쓰이지 않고 사용자에게 문장으로 보여진다.</b> 따라서 기준은
     * 판정 필드와 같다 — 글자를 바꿔 적었거나({@link Verdict#ALTERED}) 근거가 없으면
     * ({@link Verdict#MISSING}) 노출하지 않는다. 원문에 없는 요건을 "확인하세요"라고 안내하면
     * 사용자에게 존재하지 않는 숙제를 주는 것이다.
     */
    public static List<OtherVerdict> verifyOthers(EligibilityExtraction extraction, String source) {
        List<OtherVerdict> verdicts = new ArrayList<>();
        if (extraction == null) {
            return verdicts;
        }
        List<EligibilityExtraction.OtherRequirement> others = extraction.otherRequirementsOrEmpty();
        for (int i = 0; i < others.size(); i++) {
            EligibilityExtraction.OtherRequirement requirement = others.get(i);
            if (requirement == null || requirement.summary() == null || requirement.summary().isBlank()) {
                // 요약이 없으면 보여줄 문장이 없다. 근거가 있어도 쓸 수 없다
                verdicts.add(new OtherVerdict(i, requirement, Verdict.MISSING,
                        new EvidenceVerifier.Result(0, 0, 0, 0, List.of())));
                continue;
            }
            EvidenceVerifier.Result result = EvidenceVerifier.verify(requirement.evidence(), source);
            verdicts.add(new OtherVerdict(i, requirement, classify(result), result));
        }
        return verdicts;
    }

    /**
     * 노출하면 안 되는 {@code otherRequirements} 항목의 위치. 기준은 {@link #unmatchedFields}와 같다.
     *
     * <p>모델 원본({@code extraction})을 고치지 않고 위치만 따로 적는 것도 같은 이유다 —
     * 프롬프트를 고칠 때 "모델이 실제로 뭐라 했는지"를 잃지 않기 위해서다.
     */
    public static List<Integer> untrustedOtherIndexes(EligibilityExtraction extraction, String source) {
        return verifyOthers(extraction, source).stream()
                .filter(verdict -> verdict.verdict() == Verdict.ALTERED
                        || verdict.verdict() == Verdict.MISSING)
                .map(OtherVerdict::index)
                .toList();
    }

    private static void add(List<FieldVerdict> target, String field,
                            EligibilityExtraction.RangeCondition condition, String source) {
        if (condition != null) {
            add(target, field, condition.status(), condition.evidence(), source);
        }
    }

    private static void add(List<FieldVerdict> target, String field,
                            EligibilityExtraction.ListCondition condition, String source) {
        if (condition != null) {
            add(target, field, condition.status(), condition.evidence(), source);
        }
    }

    private static void add(List<FieldVerdict> target, String field, ConditionStatus status,
                            String evidence, String source) {
        if (status == null || status == ConditionStatus.UNKNOWN) {
            return;
        }
        EvidenceVerifier.Result result = EvidenceVerifier.verify(evidence, source);
        target.add(new FieldVerdict(field, status, classify(result), result));
    }

    /** 판정 필드와 기타 요건이 같은 기준으로 분류되도록 한 곳에 둔다 */
    private static Verdict classify(EvidenceVerifier.Result result) {
        if (!result.hasEvidence()) {
            return Verdict.MISSING;
        } else if (result.unverifiable()) {
            return Verdict.UNVERIFIABLE;
        } else if (result.allMatched()) {
            return Verdict.MATCHED;
        } else if (result.faithful()) {
            return Verdict.REORDERED;      // 조각은 전부 원문에 있다
        } else {
            return Verdict.ALTERED;        // 한 줄이라도 각색됐으면 그 조건은 신뢰하지 않는다
        }
    }

    private EligibilityVerification() {
    }
}
