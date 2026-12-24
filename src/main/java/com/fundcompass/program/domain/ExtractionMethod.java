package com.fundcompass.program.domain;

/** 자격 조건을 얻은 방법 */
public enum ExtractionMethod {
    /** 공고문에서 LLM이 뽑고 원문과 대조했다 */
    LLM_DOCUMENT,
    /** 출처 API가 준 필드를 변환했다. 공고문 문장이 아니라 등록 정보다 */
    API_FIELD
}
