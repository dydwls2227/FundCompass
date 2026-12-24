package com.fundcompass.chat;

import com.fundcompass.matching.dto.ProgramMatch;

import java.time.LocalDate;
import java.util.List;

/**
 * @param status    결과 종류
 * @param answer    답변 또는 안내 문장
 * @param programs  답의 근거가 된 공고. <b>판정은 서버가 계산한 값</b>이며 답변 문장에서 읽어온 것이 아니다
 * @param citations 원문과 대조를 마친 인용
 * @param asOf      판정 기준일
 */
public record ChatResponse(
        ChatStatus status,
        String answer,
        List<ProgramMatch> programs,
        List<Citation> citations,
        LocalDate asOf
) {
    /**
     * @param chunkId   문단 ID. 0이면 공고문이 아니라 우리 판정 결과다
     * @param quote     원문 그대로의 문장
     */
    public record Citation(long chunkId, long programId, String programName, String heading, String quote) {}

    static ChatResponse notice(ChatStatus status, String message, LocalDate asOf) {
        return new ChatResponse(status, message, List.of(), List.of(), asOf);
    }
}
