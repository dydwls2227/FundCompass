package com.fundcompass.matching.domain;

/**
 * 신청 전 사용자가 직접 확인해야 하는 자격요건 하나. 판정 필드로 표현할 수 없는 요건이다
 * (예: 국세 체납 없음, 휴·폐업 중 아님, 중복 수혜 제한).
 *
 * <p>두 종류를 구분한다.
 * <ul>
 *   <li>배제 조건(체납·휴폐업·참여제한) — 거의 모든 공고에 있고 대부분 걸리지 않는다.
 *       판정을 바꾸지 않고 체크리스트로만 보여준다. 이것까지 확인필요로 처리하면
 *       {@link EligibilityVerdict#ELIGIBLE}이 사실상 나오지 않는다</li>
 *   <li>갖춰야 하는 자격(장애인 등록, 특정 인증 보유) — 해당하지 않는 사람이 더 많다.
 *       우리가 물어보지 않았으므로 적격이라고 말할 수 없다</li>
 * </ul>
 *
 * <p>evidence가 원문과 대조된 항목만 여기까지 온다.
 *
 * @param summary  요건 요약 (모델이 쓴 문장)
 * @param evidence 공고 원문 인용
 * @param mustHave 갖춰야만 신청할 수 있는 자격인가
 */
public record CheckItem(String summary, String evidence, boolean mustHave) {
}
