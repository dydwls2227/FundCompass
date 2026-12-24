package com.fundcompass.program.service;

import com.fundcompass.common.Sha256;
import com.fundcompass.program.domain.ExtractionStatus;
import com.fundcompass.program.domain.Program;
import com.fundcompass.program.domain.ProgramDocument;
import com.fundcompass.program.domain.ProgramEligibility;
import com.fundcompass.program.infra.dto.EligibilityExtraction;
import com.fundcompass.program.repository.ProgramDocumentRepository;
import com.fundcompass.program.repository.ProgramEligibilityRepository;
import com.fundcompass.program.repository.ProgramRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class EligibilityBatchService {

    private static final int CONCURRENCY = 4;
    private static final int MAX_RETRIES = 2;

    // 이 횟수까지 실패하면 데이터 문제로 보고 포기한다. 그 전까지는 일시적 오류일 수 있어 다시 도전한다
    private static final int MAX_ATTEMPTS = 3;

    // 정량 조건이 담긴 표현. 많을수록 먼저 처리한다 (하루 20건 제약 아래서 가치 순으로 쌓기 위해)
    private static final Pattern CONDITION_SIGNAL = Pattern.compile(
            "(업력|매출|근로자|고용|종업원|창업)[^\\n]{0,25}?"
                    + "\\d+\\s?(년|개월|억|천만|명|인)\\s?원?\\s?(이내|이상|미만|이하)");

    private final ProgramRepository programRepository;
    private final ProgramDocumentRepository documentRepository;
    private final ProgramEligibilityRepository eligibilityRepository;
    private final EligibilityExtractor extractor;
    private final EligibilitySectionExtractor sectionExtractor;
    private final ObjectMapper objectMapper;

    @Value("${spring.ai.google.genai.chat.model}")
    private String modelId;

    /** 호출 시작 간격. 기본값은 무료 한도(분당 10회)에 맞췄다 */
    @Value("${fundcompass.extraction.call-interval-ms}")
    private long callIntervalMs;

    private long nextCallAt;

    public record BatchResult(int extracted, int failed, int remaining, boolean quotaExceeded) {}


    public BatchResult extractPending(int limit) {
        return extract(findTargets(), limit);
    }

    /** 지정한 공고를 추출한다. 이미 성공한 공고도 다시 뽑는다 */
    public BatchResult extract(List<Long> targets, int limit) {
        AtomicInteger extracted = new AtomicInteger();
        AtomicInteger failed = new AtomicInteger();
        AtomicBoolean quotaExceeded = new AtomicBoolean();

        // 응답을 기다리는 시간이 대부분이라 여러 건을 겹쳐 보낸다. 분당 호출 수는 pace()가 지킨다
        try (ExecutorService executor = Executors.newFixedThreadPool(CONCURRENCY)) {
            for (Long programId : targets.stream().limit(limit).toList()) {
                executor.submit(() -> {
                    if (quotaExceeded.get()) {
                        return;                   // 행을 만들지 않는다 -> 다음 실행에서 이어짐
                    }
                    switch (extractOne(programId)) {
                        case EXTRACTED -> extracted.incrementAndGet();
                        case FAILED -> failed.incrementAndGet();
                        case QUOTA -> quotaExceeded.set(true);
                        case MISSING -> { }
                    }
                });
            }
        }

        BatchResult result = new BatchResult(extracted.get(), failed.get(),
                targets.size() - extracted.get() - failed.get(), quotaExceeded.get());
        log.info("자격요건 추출 완료 - 성공 {}, 실패 {}, 남음 {}, 쿼터소진 {}",
                result.extracted(), result.failed(), result.remaining(), result.quotaExceeded());
        return result;
    }

    private enum Outcome { EXTRACTED, FAILED, QUOTA, MISSING }

    /** 모델 답 하나와 원문 대조 결과 */
    private record Answer(EligibilityExtraction extraction, List<String> unverified, long elapsed) {}

    private Outcome extractOne(Long programId) {
        String version = EligibilityExtractor.PROMPT_VERSION;
        Program program = programRepository.findById(programId).orElse(null);
        if (program == null) {
            return Outcome.MISSING;
        }
        List<ProgramDocument> documents = documentRepository
                .findByProgramIdAndStatus(programId, ExtractionStatus.EXTRACTED);
        // 모델에 보낸 것과 같은 문자열이라야 evidence 대조가 성립한다
        String source = extractor.buildPrompt(program, documents);
        int promptChars = source.length();
        try {
            Answer answer = ask(program, documents, source);
            List<Integer> unverifiedOthers =
                    EligibilityVerification.untrustedOtherIndexes(answer.extraction(), source);
            if (!answer.unverified().isEmpty() || !unverifiedOthers.isEmpty()) {
                log.warn("근거 미확인 - 판정·노출 제외 (programId={}): {} / 기타 요건 {}",
                        programId, answer.unverified(), unverifiedOthers);
            }
            String json = objectMapper.writeValueAsString(answer.extraction());

            // 이전 실패로 행이 남아 있을 수 있다. 공고당 1행이라 insert하면 유니크 제약 위반이다
            eligibilityRepository.save(eligibilityRepository.findByProgramId(programId)
                    .map(row -> row.markSucceeded(json, version, modelId, promptChars,
                            answer.elapsed(), answer.unverified(), unverifiedOthers))
                    .orElseGet(() -> ProgramEligibility.succeeded(programId, json, version, modelId,
                            promptChars, answer.elapsed(), answer.unverified(), unverifiedOthers))
                    .withInputHash(inputHash(source)));
            return Outcome.EXTRACTED;
        } catch (Exception e) {
            String quotaCause = quotaCauseOf(e);
            if (quotaCause != null) {
                // 최상위 메시지는 "Failed to generate content" 처럼 일반적이라 판단 근거가 남지 않는다.
                // 어느 원인이 쿼터로 판정됐는지 남겨야 오분류(진짜 429가 아닌데 중단)를 나중에 가릴 수 있다
                log.warn("쿼터 소진 - 배치 중단 (programId={}): {} | 판정 근거: {}",
                        programId, e.getMessage(), quotaCause);
                return Outcome.QUOTA;
            }
            log.warn("추출 실패 (programId={}): {}", programId, e.getMessage());
            saveFailure(programId, e.getMessage(), version, promptChars);
            return Outcome.FAILED;
        }
    }

    /**
     * 답을 받고, 쓸 수 없는 답이면 다시 묻는다.
     *
     * <ul>
     *   <li>JSON이 중간에 끊긴 답 — 같은 요청을 다시 보내면 대부분 온전하게 온다 (v7 실측 20건 중 3건)</li>
     *   <li>인용이 원문과 다른 답 — 어느 필드가 달랐는지 알려 주고 다시 묻는다</li>
     * </ul>
     */
    private Answer ask(Program program, List<ProgramDocument> documents, String source) {
        Answer first = askReadable(program, documents, source);
        if (first.unverified().isEmpty()) {
            return first;
        }
        try {
            Answer second = askOnce(program, documents, source, first.unverified());
            return second.unverified().size() < first.unverified().size() ? second : first;
        } catch (RuntimeException e) {
            return first;                         // 첫 답이 있으므로 재확인 실패는 실패가 아니다
        }
    }

    private Answer askReadable(Program program, List<ProgramDocument> documents, String source) {
        for (int retry = 0; ; retry++) {
            try {
                return askOnce(program, documents, source, List.of());
            } catch (RuntimeException e) {
                if (retry == MAX_RETRIES) {
                    throw e;
                }
                if (quotaCauseOf(e) != null) {
                    // 분당 한도는 1분이면 풀린다. 일일 한도라면 다시 걸리고 그때 멈춘다
                    log.info("호출 한도 - 1분 뒤 다시 요청 (programId={})", program.getId());
                    holdCalls(60_000);
                } else {
                    log.info("답을 읽지 못해 다시 요청 (programId={}): {}", program.getId(), e.getMessage());
                }
            }
        }
    }

    private Answer askOnce(Program program, List<ProgramDocument> documents, String source,
                           List<String> misquoted) {
        pace();
        long started = System.currentTimeMillis();
        EligibilityExtraction result = extractor.extract(program, documents, misquoted);
        if (result == null) {
            throw new IllegalStateException("모델이 빈 답을 보냈습니다");
        }
        return new Answer(result, EligibilityVerification.unmatchedFields(result, source),
                System.currentTimeMillis() - started);
    }

    private void saveFailure(Long programId, String message, String version, int promptChars) {
        try {
            // 다시 뽑다가 실패했다고 멀쩡한 이전 결과까지 버리지 않는다
            eligibilityRepository.save(eligibilityRepository.findByProgramId(programId)
                    .map(row -> row.getStatus() == ExtractionStatus.EXTRACTED ? row
                            : row.markFailed(message, version, modelId, promptChars))
                    .orElseGet(() -> ProgramEligibility.failed(
                            programId, message, version, modelId, promptChars)));
        } catch (Exception e) {
            log.warn("실패 기록을 남기지 못했습니다 (programId={}): {}", programId, e.getMessage());
        }
    }

    /** 접수 중이면서 아직 안 뽑았거나 다시 뽑아야 하는 공고. API를 부르지 않는다 */
    List<Long> findTargets() {
        Map<Long, ProgramEligibility> rows = eligibilityRepository.findAll().stream()
                .collect(Collectors.toMap(ProgramEligibility::getProgramId, Function.identity()));
        Map<Long, Program> programs = programRepository.findAll().stream()
                .collect(Collectors.toMap(Program::getId, Function.identity()));
        LocalDate today = LocalDate.now();

        Map<Long, List<ProgramDocument>> byProgram = documentRepository
                .findByStatus(ExtractionStatus.EXTRACTED).stream()
                .filter(document -> document.getExtractedText() != null
                        && !document.getExtractedText().isBlank())
                .collect(Collectors.groupingBy(ProgramDocument::getProgramId));

        byProgram.entrySet().removeIf(entry -> {
            Program program = programs.get(entry.getKey());
            // 이미 끝난 공고에 비용을 쓰지 않는다
            if (program == null || program.isClosed(today)) {
                return true;
            }
            ProgramEligibility row = rows.get(entry.getKey());
            if (row == null) {
                return false;
            }
            return row.getStatus() == ExtractionStatus.EXTRACTED
                    ? !stale(row, program, entry.getValue())
                    : row.getAttempts() >= MAX_ATTEMPTS;
        });

        return byProgram.entrySet().stream()
                .sorted(Comparator.comparingInt(
                        (Map.Entry<Long, List<ProgramDocument>> entry)
                                -> conditionSignals(entry.getValue())).reversed())
                .map(Map.Entry::getKey)
                .toList();
    }

    /**
     * 추출 결과가 있어도 다시 뽑아야 하는가.
     *
     * <ul>
     *   <li>나이를 뽑기 전 행인데 원문에 나이 문구가 있다</li>
     *   <li>추출한 뒤로 공고 내용이나 프롬프트가 바뀌었다</li>
     * </ul>
     * 해시가 없는 옛 행은 바뀌었는지 알 수 없으므로 첫 번째 이유로만 다시 뽑는다.
     */
    private boolean stale(ProgramEligibility row, Program program, List<ProgramDocument> documents) {
        if (row.getInputHash() != null) {
            return !row.getInputHash().equals(inputHash(extractor.buildPrompt(program, documents)));
        }
        return Boolean.TRUE.equals(row.getAgeMentioned());
    }

    private String inputHash(String source) {
        return Sha256.hex(EligibilityExtractor.PROMPT_VERSION + "|" + source);
    }

    // 실제로 프롬프트에 실릴 구간에서만 센다. 잘려나갈 조건은 우선순위를 줄 이유가 없다
    private int conditionSignals(List<ProgramDocument> documents) {
        int count = 0;
        for (ProgramDocument document : documents) {
            Matcher matcher = CONDITION_SIGNAL.matcher(
                    sectionExtractor.extract(document.getExtractedText()));
            while (matcher.find()) {
                count++;
            }
        }
        return count;
    }

    /**
     * 쿼터 초과로 판정되면 그 근거가 된 원인 문자열을, 아니면 {@code null}을 반환한다.
     *
     * <p>예외 타입이 아니라 메시지로 판정하는 것은 의도적이다. Spring AI가 감싸는 예외 타입은
     * 프로바이더·버전에 따라 달라지지만 429 응답 본문은 남는다. 대신 오탐 가능성이 있으므로
     * 판정 근거를 호출부가 로그로 남길 수 있게 문자열로 돌려준다.
     */
    private String quotaCauseOf(Exception exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            String message = cause.getMessage();
            if (message != null) {
                String lower = message.toLowerCase();
                if (lower.contains("429") || lower.contains("resource_exhausted")
                        || lower.contains("quota") || lower.contains("rate limit")) {
                    return cause.getClass().getSimpleName() + ": "
                            + message.replaceAll("\\s+", " ")
                                    .substring(0, Math.min(message.replaceAll("\\s+", " ").length(), 900));
                }
            }
            if (cause.getCause() == cause) {
                break;
            }
        }
        return null;
    }

    /** 다른 스레드의 호출까지 함께 미룬다 */
    private synchronized void holdCalls(long millis) {
        nextCallAt = Math.max(nextCallAt, System.currentTimeMillis() + millis);
    }

    /** 호출 시작 간격을 지킨다. 여러 스레드가 불러도 한 번에 하나씩 통과한다 */
    private synchronized void pace() {
        long wait = nextCallAt - System.currentTimeMillis();
        if (wait > 0) {
            try {
                Thread.sleep(wait);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        nextCallAt = System.currentTimeMillis() + callIntervalMs;
    }
}
