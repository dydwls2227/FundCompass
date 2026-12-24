package com.fundcompass.chat;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * 상담 API. 질문의 의도를 모델로 분류하지 않고 <b>어느 화면에서 물었는지</b>로 나눈다.
 * 분류가 틀려 엉뚱한 범위에서 찾는 일이 생기지 않는다.
 */
@RestController
@RequiredArgsConstructor
public class ChatController {

    private final ChatService chatService;

    /** 찾기 — 매칭 결과 화면 */
    @PostMapping("/api/chat")
    public ChatResponse find(@Valid @RequestBody ChatRequest request) {
        return chatService.find(request);
    }

    /** 묻기 — 공고 상세 화면 */
    @PostMapping("/api/programs/{programId}/chat")
    public ResponseEntity<ChatResponse> ask(@PathVariable long programId, @Valid @RequestBody ChatRequest request) {
        return ResponseEntity.of(chatService.ask(programId, request));
    }
}
