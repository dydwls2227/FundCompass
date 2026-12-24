package com.fundcompass.program.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

class AgeMentionScannerTest {

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "만 39세 이하인 자,true",
            "만19 세 ~ 39 세,true",
            "청년 창업가 모집,true",
            "연령 제한 없음,true",
            "중장년 기술창업,true",
            "국세 및 지방세 체납이 없을 것,false",
            "20세대 이상 공동주택,false",
            "업력 7년 이내 소상공인,false"})
    @DisplayName("나이 이야기를 넓게 잡되 세금·세대는 거른다")
    void 나이_문구(String text, boolean expected) {
        assertThat(AgeMentionScanner.mentionsAge(text)).isEqualTo(expected);
    }
}
