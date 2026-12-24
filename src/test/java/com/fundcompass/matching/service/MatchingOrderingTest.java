package com.fundcompass.matching.service;

import com.fundcompass.matching.domain.EligibilityVerdict;
import com.fundcompass.matching.dto.ProgramMatch;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * F6 랭킹이 판정 순서를 뒤집지 않는지 확인한다. DB·API 없이 돈다.
 */
class MatchingOrderingTest {

    private ProgramMatch match(long id, EligibilityVerdict verdict, Integer daysLeft, Double relevance) {
        return new ProgramMatch(id, "공고" + id, null, null,
                daysLeft == null ? null : LocalDate.now().plusDays(daysLeft), daysLeft, false,
                verdict, 3, List.of(), List.of(), null, List.of(), relevance,
                null, null, null);
    }

    @Test
    @DisplayName("유사도가 높아도 확인필요가 적격을 앞서지 않는다")
    void 판정_우선() {
        var eligibleLow = match(1, EligibilityVerdict.ELIGIBLE, 30, 0.10);
        var reviewHigh = match(2, EligibilityVerdict.NEEDS_REVIEW, 1, 0.95);

        var sorted = List.of(reviewHigh, eligibleLow).stream()
                .sorted(MatchingService.ordering(true)).toList();

        assertThat(sorted).extracting(ProgramMatch::programId).containsExactly(1L, 2L);
    }

    @Test
    @DisplayName("같은 판정 안에서는 유사도순, 임베딩 없는 공고는 뒤로")
    void 판정_안에서_유사도순() {
        var near = match(1, EligibilityVerdict.ELIGIBLE, 60, 0.80);
        var far = match(2, EligibilityVerdict.ELIGIBLE, 3, 0.20);
        var none = match(3, EligibilityVerdict.ELIGIBLE, 1, null);

        var ranked = List.of(none, far, near).stream()
                .sorted(MatchingService.ordering(true)).toList();
        assertThat(ranked).extracting(ProgramMatch::programId).containsExactly(1L, 2L, 3L);

        // 니즈가 없으면 기존대로 마감 임박순
        var byDeadline = List.of(near, far, none).stream()
                .sorted(MatchingService.ordering(false)).toList();
        assertThat(byDeadline).extracting(ProgramMatch::programId).containsExactly(3L, 2L, 1L);
    }
}
