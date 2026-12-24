package com.fundcompass.chat;

/** 상담이 어떻게 끝났는가. 화면은 이 값으로 안내 문구를 정한다 */
public enum ChatStatus {
    /** 원문 인용이 확인된 답 */
    ANSWERED,
    /** 신청을 검토할 수 있는 공고가 하나도 없다 */
    NO_CANDIDATE,
    /** 후보 공고에서 질문에 답할 문장을 찾지 못했다 */
    NO_EVIDENCE,
    /** 답을 만들지 못했거나 인용이 원문과 달라 버렸다. 찾은 원문만 보여준다 */
    SOURCE_ONLY,
    /** 검색 자체를 할 수 없다 (키 없음, 외부 API 장애) */
    UNAVAILABLE
}
