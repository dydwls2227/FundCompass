/** 폼 선택지. 백엔드 정규화가 실제로 다루는 값에 맞춘다 */

export const PROVINCES = [
  "서울특별시", "부산광역시", "대구광역시", "인천광역시", "광주광역시",
  "대전광역시", "울산광역시", "세종특별자치시", "경기도", "강원특별자치도",
  "충청북도", "충청남도", "전북특별자치도", "전라남도", "경상북도",
  "경상남도", "제주특별자치도",
] as const;

/**
 * 사업자 유형. 규모와 형태는 서로 다른 질문이라 나눠 묻는다.
 * 하나로 물으면 "소상공인이면서 법인"을 답할 수 없고, 판정도 형태를 모른 채 하게 된다.
 */
export const BUSINESS_SCALES = [
  { value: "소상공인", hint: "상시근로자 5인(제조업 10인) 미만" },
  { value: "소기업", hint: "소상공인보다 크고 소기업 매출 기준 이하" },
  { value: "중소기업", hint: "소기업보다 큼" },
  { value: "중견기업", hint: "" },
] as const;

export const LEGAL_FORMS = [
  { value: "개인사업자", hint: "" },
  { value: "법인사업자", hint: "" },
] as const;

export const CERTIFICATIONS = [
  { value: "벤처기업", hint: "" },
  { value: "사회적기업", hint: "" },
  { value: "협동조합", hint: "" },
] as const;

export const REVENUE_BANDS = [
  { value: "UNDER_1", label: "1억원 미만" },
  { value: "UNDER_3", label: "1억 ~ 3억원" },
  { value: "UNDER_10", label: "3억 ~ 10억원" },
  { value: "UNDER_30", label: "10억 ~ 30억원" },
  { value: "UNDER_80", label: "30억 ~ 80억원" },
  { value: "UNDER_120", label: "80억 ~ 120억원" },
  { value: "OVER_120", label: "120억원 이상" },
] as const;
