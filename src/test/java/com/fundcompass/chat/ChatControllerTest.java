package com.fundcompass.chat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.LocalDate;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 요청 검증과 직렬화만 본다. 상담 서비스는 대역이라 외부 API를 부르지 않는다 */
@SpringBootTest(properties = "fundcompass.chat.requests-per-minute=1000")
class ChatControllerTest {

    @Autowired WebApplicationContext context;
    @MockitoBean ChatService chatService;

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"question\":\"서류?\"}",
            "{\"profile\":{},\"question\":\" \"}",
            "{\"profile\":{},\"question\":\"서류?\",\"history\":[{\"role\":\"SYSTEM\",\"content\":\"x\"}]}"})
    @DisplayName("프로필이나 질문이 없거나 대화 역할이 이상하면 400")
    void 잘못된_요청(String body) throws Exception {
        mvc().perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("200자를 넘는 질문은 400")
    void 긴_질문() throws Exception {
        mvc().perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON)
                .content("{\"profile\":{},\"question\":\"" + "가".repeat(201) + "\"}")).andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("정상 요청은 상태와 기준일을 내려주고, 없는 공고는 404")
    void 정상() throws Exception {
        String body = "{\"profile\":{\"birthYearMonth\":\"1995-03\"},\"question\":\"서류?\",\"history\":[]}";
        when(chatService.find(any())).thenReturn(
                ChatResponse.notice(ChatStatus.NO_EVIDENCE, "없음", LocalDate.of(2026, 12, 25)));
        mvc().perform(post("/api/chat").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NO_EVIDENCE"))
                .andExpect(jsonPath("$.asOf").value("2026-12-25"));
        when(chatService.ask(anyLong(), any())).thenReturn(Optional.empty());
        mvc().perform(post("/api/programs/1/chat").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound());
    }

    private MockMvc mvc() {
        return MockMvcBuilders.webAppContextSetup(context).build();
    }
}
