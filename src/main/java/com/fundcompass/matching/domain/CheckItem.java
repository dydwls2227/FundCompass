package com.fundcompass.matching.domain;

/**
 * 신청 전 사용자가 직접 확인해야 하는 자격요건 하나. 판정 필드 6개로 표현할 수 없는 요건이다
 * (예: 국세 체납 없음, 휴·폐업 중 아님, 중복 수혜 제한).
 *
 * <p><b>판정에 영향을 주지 않는다.</b> 거의 모든 공고에 이런 요건이 있으므로 이를 확인필요로
 * 처리하면 {@link EligibilityVerdict#ELIGIBLE}이 다시 발생하지 않는다(NOT_STATED 결정과 같은 문제).
 * 판정은 그대로 두고 체크리스트로 함께 보여준다.
 *
 * <p>evidence가 원문과 대조된 항목만 여기까지 온다.
 *
 * @param summary  요건 요약 (모델이 쓴 문장)
 * @param evidence 공고 원문 인용
 */
public record CheckItem(String summary, String evidence) {
}
