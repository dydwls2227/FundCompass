package com.fundcompass.eval;

import com.fundcompass.matching.domain.EligibilityVerdict;

import java.util.List;

/**
 * 판정 채점표. 정확도 하나로 말하지 않는다 — 정답의 60%가 부적격이라
 * "전부 부적격"이라고만 답해도 60점이 나온다.
 */
record VerdictScore(int[][] matrix) {

    static VerdictScore of(List<EligibilityVerdict[]> expectedAndActual) {
        int size = EligibilityVerdict.values().length;
        int[][] matrix = new int[size][size];
        expectedAndActual.forEach(pair -> matrix[pair[0].ordinal()][pair[1].ordinal()]++);
        return new VerdictScore(matrix);
    }

    int count(EligibilityVerdict expected, EligibilityVerdict actual) {
        return matrix[expected.ordinal()][actual.ordinal()];
    }

    int expected(EligibilityVerdict verdict) {
        int sum = 0;
        for (EligibilityVerdict actual : EligibilityVerdict.values()) {
            sum += count(verdict, actual);
        }
        return sum;
    }

    int predicted(EligibilityVerdict verdict) {
        int sum = 0;
        for (EligibilityVerdict expected : EligibilityVerdict.values()) {
            sum += count(expected, verdict);
        }
        return sum;
    }

    int correct() {
        int sum = 0;
        for (EligibilityVerdict verdict : EligibilityVerdict.values()) {
            sum += count(verdict, verdict);
        }
        return sum;
    }

    /** 가장 나쁜 오류. 신청할 수 있는데 안 된다고 안내한 수 */
    int wronglyRejected() {
        return count(EligibilityVerdict.ELIGIBLE, EligibilityVerdict.INELIGIBLE);
    }

    /** 신청할 수 없는데 된다고 안내한 수 */
    int wronglyApproved() {
        return count(EligibilityVerdict.INELIGIBLE, EligibilityVerdict.ELIGIBLE);
    }

    String report(String title) {
        StringBuilder sb = new StringBuilder("\n[" + title + "]\n");
        sb.append(String.format("%-14s", "정답 \\ 엔진"));
        for (EligibilityVerdict v : EligibilityVerdict.values()) {
            sb.append(String.format("%14s", v));
        }
        sb.append('\n');
        for (EligibilityVerdict e : EligibilityVerdict.values()) {
            sb.append(String.format("%-14s", e));
            for (EligibilityVerdict a : EligibilityVerdict.values()) {
                sb.append(String.format("%14d", count(e, a)));
            }
            sb.append(String.format("   맞힘 %d/%d%n", count(e, e), expected(e)));
        }
        EligibilityVerdict ok = EligibilityVerdict.ELIGIBLE;
        EligibilityVerdict no = EligibilityVerdict.INELIGIBLE;
        sb.append(String.format("일치 %d%n", correct()));
        sb.append(String.format("적격 정밀도 %d/%d%n", count(ok, ok), predicted(ok)));
        sb.append(String.format("틀린 부적격(실제 적격) %d/%d%n", wronglyRejected(), predicted(no)));
        sb.append(String.format("틀린 적격(실제 부적격) %d%n", wronglyApproved()));
        sb.append(String.format("확인필요 %d%n", predicted(EligibilityVerdict.NEEDS_REVIEW)));
        return sb.toString();
    }
}
