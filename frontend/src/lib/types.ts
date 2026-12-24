// 백엔드 DTO 대응. 서버가 내려주는 모양을 그대로 따른다.

export type ConditionVerdict = "SATISFIED" | "VIOLATED" | "UNKNOWN";
export type EligibilityVerdict = "ELIGIBLE" | "INELIGIBLE" | "NEEDS_REVIEW";

/** 판정하지 못한 이유. 사용자에게 요구할 행동이 서로 다르다 */
export type UnknownReason =
  | "NOT_STATED"              // 공고에 조건이 없음 — 할 일 없음
  | "EVIDENCE_UNTRUSTED"      // 근거 신뢰 불가 — 할 일 없음
  | "PROFILE_MISSING"         // 사용자가 값을 안 냄 — 입력하면 해소
  | "NOT_NORMALIZABLE"        // 우리가 해석 못함 — 할 일 없음
  | "BAND_STRADDLES_BOUNDARY" // 매출 구간이 경계를 걸침 — 입력하면 해소
  | "NOT_FOUNDED_YET"         // 창업 전이라 비교할 값이 없음 — 공고에 확인
  | "NOT_APPLICABLE"          // 창업 전이라 적용되지 않는 조건 — 할 일 없음
  | "NEEDS_EXCEPTION_CHECK"   // 병역 연장·공고일 기준 등 예외 확인 필요
  | "SOURCE_INVALID"          // 출처에 등록된 값이 비정상
  | "NOT_EXTRACTED";          // 아직 뽑지 않은 조건

export type RevenueBand =
  | "UNDER_1" | "UNDER_3" | "UNDER_10" | "UNDER_30"
  | "UNDER_80" | "UNDER_120" | "OVER_120";

export interface ConditionResult {
  field: string;
  label: string;
  verdict: ConditionVerdict;
  unknownReason: UnknownReason | null;
  requirement: string | null;
  actual: string | null;
  evidence: string | null;
  eligibleFrom: string | null;
}

/** 판정하지 않은 기타 자격요건. 원문 대조를 통과한 것만 내려온다 */
export interface CheckItem {
  summary: string;
  evidence: string | null;
  /** 갖춰야만 신청할 수 있는 자격. 남아 있으면 신청 가능으로 판정하지 않는다 */
  mustHave: boolean;
}

export type ProgramSource = "BIZINFO" | "YOUTH_CENTER";
/** 조건을 얻은 방법. LLM_DOCUMENT는 공고문 인용, API_FIELD는 출처에 등록된 값이다 */
export type ExtractionMethod = "LLM_DOCUMENT" | "API_FIELD";

export interface ProgramMatch {
  programId: number;
  name: string;
  institution: string | null;
  detailUrl: string | null;
  applyEndDate: string | null;
  daysLeft: number | null;
  closed: boolean;
  verdict: EligibilityVerdict;
  judgedCount: number;
  conditions: ConditionResult[];
  actionable: ConditionResult[];
  eligibleFrom: string | null;
  /** 이전 버전 서버 응답에는 없을 수 있다 */
  checkItems?: CheckItem[];
  /** 니즈 문장과의 유사도(0~1). 순서에만 쓰이고 판정과 무관하다 */
  relevance?: number | null;
  source: ProgramSource;
  /** 출처에서 마지막으로 확인한 시각 */
  lastVerifiedAt: string | null;
  method: ExtractionMethod;
}

export interface MatchResponse {
  counts: Record<EligibilityVerdict, number>;
  verdict: EligibilityVerdict | null;
  items: ProgramMatch[];
  totalMatched: number;
  excludedClosed: number;
  /** true면 items가 니즈 유사도순이다 */
  rankedByNeeds?: boolean;
  /** 판정 기준일 */
  asOf: string;
  ruleVersion: string;
}

export type ChatStatus = "ANSWERED" | "NO_CANDIDATE" | "NO_EVIDENCE" | "SOURCE_ONLY" | "UNAVAILABLE";

export interface ChatMessage {
  role: "USER" | "ASSISTANT";
  content: string;
}

/** 서버가 원문과 대조를 마친 인용 */
export interface Citation {
  /** 0이면 공고문이 아니라 판정 결과다 */
  chunkId: number;
  programId: number;
  programName: string;
  heading: string | null;
  quote: string;
}

export interface ChatResponse {
  status: ChatStatus;
  answer: string;
  programs: ProgramMatch[];
  citations: Citation[];
  asOf: string;
}

export interface ExplanationResponse {
  programId: number;
  explanation: string | null;
  generated: boolean;
  note: string | null;
}

export type FounderStage = "PRE_FOUNDER" | "FOUNDED";

export interface Profile {
  /** 대표자 생년월 "1995-03". 일은 받지 않는다 */
  birthYearMonth?: string | null;
  founderStage?: FounderStage | null;
  foundedOn?: string | null;
  revenueBand?: RevenueBand | null;
  employeeCount?: number | null;
  province?: string | null;
  city?: string | null;
  industryName?: string | null;
  businessTypes?: string[];
  /** 필요한 자금을 자유롭게 쓴 문장. 판정에는 쓰이지 않고 결과 순서에만 쓰인다 */
  needs?: string | null;
}
