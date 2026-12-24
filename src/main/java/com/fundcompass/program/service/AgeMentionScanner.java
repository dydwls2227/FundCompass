package com.fundcompass.program.service;

import com.fundcompass.program.domain.ExtractionStatus;
import com.fundcompass.program.domain.Program;
import com.fundcompass.program.domain.ProgramDocument;
import com.fundcompass.program.domain.ProgramEligibility;
import com.fundcompass.program.repository.ProgramDocumentRepository;
import com.fundcompass.program.repository.ProgramEligibilityRepository;
import com.fundcompass.program.repository.ProgramRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.regex.Pattern;

/**
 * 나이 조건을 뽑기 전에 저장된 공고의 원문에 나이 문구가 있는지 훑는다. LLM 호출 0회.
 *
 * <p>이 결과로 나이를 <b>판정하지 않는다.</b> "없음"을 확인해 다시 추출할 대상을 줄일 뿐이다.
 * 그래서 넓게 잡는다 — 잘못 "있음"이라고 하면 LLM을 한 번 더 부르지만,
 * 잘못 "없음"이라고 하면 나이가 안 맞는 사람에게 적격이라고 안내한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgeMentionScanner {

    private static final Pattern AGE = Pattern.compile(
            "\\d{2}\\s*세(?!\\s*(대|트|부))|연령|청년|청소년|중장년|신중년|장년층|시니어|고령자|은퇴자");

    private final ProgramRepository programRepository;
    private final ProgramDocumentRepository documentRepository;
    private final ProgramEligibilityRepository eligibilityRepository;

    public record ScanResult(int mentioned, int notMentioned) {}

    /** 나이를 뽑지 않은 행 전부를 훑는다. 여러 번 돌려도 결과가 같다 */
    @Transactional
    public ScanResult scan() {
        int mentioned = 0, notMentioned = 0;
        for (ProgramEligibility row : eligibilityRepository.findWithoutAge()) {
            Program program = programRepository.findById(row.getProgramId()).orElseThrow();
            boolean found = mentionsAge(program.getName()) || mentionsAge(program.getTargetName())
                    || mentionsAge(program.getHashtags()) || mentionsAge(program.getSummaryHtml())
                    || documentRepository.findByProgramIdAndStatus(row.getProgramId(), ExtractionStatus.EXTRACTED)
                            .stream().map(ProgramDocument::getExtractedText).anyMatch(AgeMentionScanner::mentionsAge);
            row.markAgeMentioned(found);
            if (found) {
                mentioned++;
            } else {
                notMentioned++;
            }
        }
        log.info("나이 문구 확인 완료 - 있음 {}, 없음 {}", mentioned, notMentioned);
        return new ScanResult(mentioned, notMentioned);
    }

    static boolean mentionsAge(String text) {
        return text != null && AGE.matcher(text).find();
    }
}
