package com.fundcompass.chat;

import com.fundcompass.matching.dto.ProfileRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 상담 질문 하나. 서버는 대화를 저장하지 않으므로 이전 대화는 브라우저가 함께 보낸다.
 *
 * @param profile  판정에 쓸 프로필. 브라우저가 계산한 판정 결과는 받지 않고 서버가 매번 다시 판정한다
 * @param question 질문
 * @param history  최근 대화. 오래된 것이 먼저다
 */
public record ChatRequest(
        @NotNull(message = "프로필이 필요합니다") @Valid ProfileRequest profile,
        @NotBlank(message = "질문을 입력해 주세요")
        @Size(max = 200, message = "질문은 200자 이내로 입력해 주세요") String question,
        @Size(max = 6, message = "이전 대화는 6개까지 보낼 수 있습니다") List<@Valid Message> history
) {
    public enum Role { USER, ASSISTANT }

    public record Message(@NotNull Role role, @NotBlank @Size(max = 2000) String content) {}

    public List<Message> historyOrEmpty() {
        return history == null ? List.of() : history;
    }
}
