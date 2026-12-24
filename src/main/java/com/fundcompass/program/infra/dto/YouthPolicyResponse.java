package com.fundcompass.program.infra.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/** 온통청년 정책 API 응답 {@code {resultCode, resultMessage, result: {pagging, youthPolicyList}}} */
@JsonIgnoreProperties(ignoreUnknown = true)
public record YouthPolicyResponse(Integer resultCode, String resultMessage, Result result) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Result(Paging pagging, List<YouthPolicyItem> youthPolicyList) {}

    /** {@code pagging}은 출처의 표기 그대로다 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Paging(Integer totCount, Integer pageNum, Integer pageSize) {}

    /**
     * 정책 하나. 학력·취업·소득 코드는 의미를 확인하기 전이라 원본으로만 남긴다.
     *
     * @param aplyYmd          신청기간 {@code 20260101 ~ 20261231}. 여러 차수는 {@code \N}으로 이어진다
     * @param sprtTrgtAgeLmtYn 나이 제한 여부. {@code N}이면 제한 없음
     * @param zipCd            신청 가능한 시군구 코드 목록(쉼표 구분)
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record YouthPolicyItem(
            String plcyNo, String plcyNm, String plcyExplnCn, String plcySprtCn, String aplyYmd,
            String sprtTrgtMinAge, String sprtTrgtMaxAge, String sprtTrgtAgeLmtYn,
            String jobCd, String schoolCd, String earnCndSeCd, String earnMinAmt, String earnMaxAmt,
            String sprvsnInstCdNm, String operInstCdNm, String plcyAplyMthdCn,
            String aplyUrlAddr, String refUrlAddr1, String refUrlAddr2, String zipCd
    ) {}
}
