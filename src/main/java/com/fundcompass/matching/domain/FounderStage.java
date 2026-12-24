package com.fundcompass.matching.domain;

/** 창업 전과 "창업일을 입력하지 않음"은 다르다. 앞은 업력이 없는 것이고 뒤는 모르는 것이다 */
public enum FounderStage {
    /** 아직 사업자등록 전 */
    PRE_FOUNDER,
    /** 창업함. 창업일은 비어 있을 수 있다 */
    FOUNDED
}
