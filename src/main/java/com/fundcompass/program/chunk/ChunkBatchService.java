package com.fundcompass.program.chunk;

import com.fundcompass.common.Sha256;
import com.fundcompass.program.chunk.ChunkRepository.NewChunk;
import com.fundcompass.program.chunk.ChunkRepository.Pending;
import com.fundcompass.program.domain.ExtractionStatus;
import com.fundcompass.program.domain.Program;
import com.fundcompass.program.domain.ProgramDocument;
import com.fundcompass.program.embedding.GeminiEmbeddingClient;
import com.fundcompass.program.embedding.ProgramEmbeddingText;
import com.fundcompass.program.repository.ProgramDocumentRepository;
import com.fundcompass.program.repository.ProgramRepository;
import com.fundcompass.program.service.EvidenceVerifier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 공고문을 문단으로 나눠 저장하고 임베딩한다. 두 단계를 나눈 이유는 비용이다 —
 * 나누기는 공짜라 언제든 다시 해도 되고, 임베딩은 <b>새로 생긴 문단만</b> 계산한다.
 */
@Slf4j
@Service
public class ChunkBatchService {

    private static final int BATCH_SIZE = 50;

    /** 신청자가 채우는 양식 파일. 질문에 답할 내용이 없는데 전체 문단의 14%를 차지했다 */
    private static final Pattern FORM_FILE = Pattern.compile("신청서|서식|양식|동의서|계획서");
    private static final Pattern NOTICE_FILE = Pattern.compile("공고|안내|모집|요강|지침");

    private final ProgramRepository programRepository;
    private final ProgramDocumentRepository documentRepository;
    private final ChunkRepository chunkRepository;
    private final GeminiEmbeddingClient client;

    public ChunkBatchService(ProgramRepository programRepository, ProgramDocumentRepository documentRepository,
                             ChunkRepository chunkRepository,
                             @Qualifier("documentEmbeddingClient") GeminiEmbeddingClient client) {
        this.programRepository = programRepository;
        this.documentRepository = documentRepository;
        this.chunkRepository = chunkRepository;
        this.client = client;
    }

    public record ChunkResult(int programs, int inserted, int deleted) {}

    public record EmbedResult(int embedded, boolean quotaExceeded) {}

    /** 접수 중인 공고 전체 */
    public ChunkResult rebuildOpen() {
        LocalDate today = LocalDate.now();
        return rebuild(programRepository.findAll().stream().filter(p -> !p.isClosed(today)).toList());
    }

    public ChunkResult rebuild(Collection<Program> programs) {
        int inserted = 0, deleted = 0;
        for (Program program : programs) {
            List<NewChunk> chunks = chunksOf(program);
            Set<String> existing = chunkRepository.findHashes(program.getId());
            List<NewChunk> fresh = chunks.stream().filter(c -> !existing.contains(c.hash())).toList();
            deleted += chunkRepository.deleteMissing(program.getId(),
                    chunks.stream().map(NewChunk::hash).toList());
            chunkRepository.insert(program.getId(), fresh);
            inserted += fresh.size();
        }
        log.info("문단 나누기 완료 - 공고 {}건, 추가 {}, 삭제 {}", programs.size(), inserted, deleted);
        return new ChunkResult(programs.size(), inserted, deleted);
    }

    List<NewChunk> chunksOf(Program program) {
        List<NewChunk> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        add(result, seen, program, null, basics(program));
        // 같은 공고문이 HWP와 PDF로 함께 올라온다. 긴 쪽부터 넣고 같은 내용은 건너뛴다
        documentRepository.findByProgramIdAndStatus(program.getId(), ExtractionStatus.EXTRACTED).stream()
                .filter(d -> d.getExtractedText() != null)
                .filter(d -> !isFormFile(d.getFileName()))
                .sorted(Comparator.comparingInt((ProgramDocument d) -> d.getExtractedText().length()).reversed())
                .forEach(d -> add(result, seen, program, d.getId(), d.getExtractedText()));
        return result;
    }

    static boolean isFormFile(String fileName) {
        return fileName != null && FORM_FILE.matcher(fileName).find() && !NOTICE_FILE.matcher(fileName).find();
    }

    private void add(List<NewChunk> result, Set<String> seen, Program program, Long documentId, String text) {
        for (TextChunker.Chunk chunk : TextChunker.split(text)) {
            // 형식이 다르면 나뉜 자리도 조금 다르다. 앞부분 글자만 비교해 같은 문단을 알아챈다
            String squeezed = EvidenceVerifier.squeeze(chunk.content());
            String key = squeezed.substring(0, Math.min(squeezed.length(), 60));
            if (!seen.add(key)) {
                continue;
            }
            String heading = chunk.heading() == null ? null
                    : chunk.heading().substring(0, Math.min(chunk.heading().length(), 200));
            String input = embeddingText(program.getName(), heading, chunk.content());
            result.add(new NewChunk(documentId, result.size(), heading, chunk.content(), chunk.start(),
                    chunk.end(), Sha256.hex(client.model() + "|" + client.dimensions() + "|" + input)));
        }
    }

    /** 첨부문서가 없거나 양식뿐인 공고도 기간·방법·문의는 답할 수 있게 한다 */
    private String basics(Program program) {
        StringBuilder text = new StringBuilder();
        line(text, "신청기간", program.getApplyPeriodRaw());
        line(text, "소관기관", program.getSupervisingInstitution());
        line(text, "수행기관", program.getExecutingInstitution());
        line(text, "신청방법", ProgramEmbeddingText.stripHtml(program.getApplyMethod()));
        line(text, "문의처", program.getContact());
        line(text, "사업개요", ProgramEmbeddingText.stripHtml(program.getSummaryHtml()));
        return text.toString();
    }

    private void line(StringBuilder text, String label, String value) {
        if (value != null && !value.isBlank()) {
            text.append(label).append(": ").append(value.strip()).append('\n');
        }
    }

    /** 문단만 떼어 놓으면 어느 사업의 "지원대상"인지 알 수 없다. 공고명과 소제목을 함께 넣는다 */
    static String embeddingText(String programName, String heading, String content) {
        return programName + (heading == null ? "" : " > " + heading) + "\n" + content;
    }

    /**
     * 아직 임베딩하지 않은 문단을 계산한다. 멈췄다가 다시 불러도 남은 것부터 이어진다.
     *
     * @param programIds 먼저 채울 공고. 비어 있으면 전체에서 고른다
     */
    public EmbedResult embedPending(Collection<Long> programIds, int limit, long intervalMs) {
        if (!client.enabled()) {
            throw new IllegalStateException("공고 임베딩 키(GEMINI_API_KEY)가 없습니다");
        }
        int embedded = 0;
        boolean waited = false;
        while (embedded < limit) {
            int size = Math.min(BATCH_SIZE, limit - embedded);
            List<Pending> batch = programIds.isEmpty() ? chunkRepository.findPending(size)
                    : chunkRepository.findPendingOf(programIds, size);
            if (batch.isEmpty()) {
                break;
            }
            try {
                List<float[]> vectors = client.embedAll(batch.stream()
                        .map(c -> embeddingText(c.programName(), c.heading(), c.content())).toList(),
                        GeminiEmbeddingClient.TASK_DOCUMENT);
                chunkRepository.saveEmbeddings(batch, vectors, client.model());
            } catch (RuntimeException e) {
                if (!GeminiEmbeddingClient.isQuota(e)) {
                    throw e;
                }
                if (waited) {
                    log.warn("호출 한도로 중단 - {}개 완료: {}", embedded, e.getMessage());
                    return new EmbedResult(embedded, true);
                }
                waited = true;                    // 분당 한도면 1분 뒤 풀린다. 또 걸리면 일일 한도다
                sleep(60_000);
                continue;
            }
            waited = false;
            embedded += batch.size();
            log.info("문단 임베딩 {}개 완료", embedded);
            sleep(intervalMs);
        }
        return new EmbedResult(embedded, false);
    }

    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("임베딩이 중단됐습니다", e);
        }
    }
}
