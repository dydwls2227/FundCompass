package com.fundcompass.program.service;

import com.fundcompass.matching.domain.CheckItem;
import com.fundcompass.matching.domain.ConditionResult;
import com.fundcompass.matching.domain.EligibilityVerdict;
import com.fundcompass.matching.domain.MatchResult;
import com.fundcompass.program.infra.dto.EligibilityExtraction;
import com.fundcompass.program.infra.dto.EligibilityExtraction.OtherRequirement;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 판정 필드 밖의 자격요건(otherRequirements) 검증. DB·API 없이 돈다.
 */
class OtherRequirementVerificationTest {

    private static final String SOURCE = """
            [첨부문서: 공고문.hwp]
            ㅇ 지원대상: 대구지역 내 본사를 둔 중소기업
            ※ 국세 및 지방세 체납 기업은 신청 불가
            ※ 휴·폐업 중인 기업은 지원 대상에서 제외
            """;

    private EligibilityExtraction extraction(List<OtherRequirement> others) {
        return new EligibilityExtraction(null, null, null, null, null, null, others, null);
    }

    @Test
    @DisplayName("원문 그대로 인용한 항목은 통과, 각색·근거 없음은 걸러진다")
    void 각색_검출() {
        var e = extraction(List.of(
                new OtherRequirement("국세·지방세 체납이 없을 것",
                        "※ 국세 및 지방세 체납 기업은 신청 불가"),          // 0: 원문 그대로
                new OtherRequirement("휴·폐업 중인 기업은 신청할 수 없음",
                        "※ 휴·폐업 중인 기업은 지원 대상에서 배제"),        // 1: 끝 단어 각색
                new OtherRequirement("벤처기업 인증 보유", null),          // 2: 근거 없음
                new OtherRequirement(" ", "※ 국세 및 지방세 체납 기업은 신청 불가") // 3: 요약 없음
        ));

        assertThat(EligibilityVerification.untrustedOtherIndexes(e, SOURCE))
                .containsExactly(1, 2, 3);
    }

    @Test
    @DisplayName("v5 이전 행(필드 없음)은 검증 대상이 없다")
    void 이전_버전() {
        assertThat(EligibilityVerification.untrustedOtherIndexes(extraction(null), SOURCE)).isEmpty();
        assertThat(extraction(null).otherRequirementsOrEmpty()).isEmpty();
    }

    @Test
    @DisplayName("확인 사항이 있어도 판정은 바뀌지 않는다")
    void 판정_불변() {
        List<ConditionResult> conditions = List.of(
                ConditionResult.satisfied("regions", "지역", "대구광역시", "대구광역시", "ㅇ 대구"));
        List<CheckItem> items = List.of(new CheckItem("국세·지방세 체납이 없을 것", "※ 체납", false));

        MatchResult without = MatchResult.of(1L, conditions);
        MatchResult with = MatchResult.of(1L, conditions, items);

        assertThat(without.verdict()).isEqualTo(EligibilityVerdict.ELIGIBLE);
        assertThat(with.verdict()).isEqualTo(EligibilityVerdict.ELIGIBLE);
        assertThat(with.checkItems()).hasSize(1);
        assertThat(without.checkItems()).isEmpty();
    }
}
