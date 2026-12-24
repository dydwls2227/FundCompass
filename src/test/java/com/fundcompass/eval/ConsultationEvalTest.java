package com.fundcompass.eval;

import com.fundcompass.chat.ChatRequest;
import com.fundcompass.chat.ChatResponse;
import com.fundcompass.chat.ChatService;
import com.fundcompass.chat.ChatStatus;
import com.fundcompass.chat.ChunkSearcher;
import com.fundcompass.matching.domain.EligibilityVerdict;
import com.fundcompass.matching.dto.ProfileRequest;
import com.fundcompass.matching.dto.ProgramMatch;
import com.fundcompass.matching.service.MatchingService;
import com.fundcompass.program.chunk.ChunkRepository.Hit;
import com.fundcompass.program.service.EvidenceVerifier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.function.Predicate;

/**
 * 상담 질문 50개로 검색과 답변을 채점한다. <b>유료 API를 부른다</b> (질문당 임베딩 3회, 답변 1회).
 *
 * <p>찾기는 세 방식을 비교한다 — A 유사도만, B 규칙으로 거른 뒤 검색, C 실제 서비스(하한 + 인용 검증).
 * 충실도(답이 원문과 뜻이 같은가)는 코드로 채점할 수 없어 답변을 그대로 적어 사람이 본다.
 *
 * <pre>./gradlew test -Pmanual --tests '*ConsultationEvalTest' -Deval.out=결과파일 [-Deval.ids=Q01,Q02]</pre>
 */
@Tag("manual")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class ConsultationEvalTest {

    private static final Path DIR = Path.of("docs/eval");
    private static final int K = 5;

    @Autowired ChatService chatService;
    @Autowired ChunkSearcher searcher;
    @Autowired MatchingService matchingService;
    @Autowired ObjectMapper mapper;

    private record Outcome(JsonNode q, Boolean hitA, Boolean hitB, int ineligibleA, int shownA, int ineligibleB,
                           int shownB, double topA, double topB, ChatResponse response) {
        boolean is(String field, String value) {
            return q.get(field).asString().equals(value);
        }
    }

    @Test
    @DisplayName("상담 정답표 채점")
    void 채점() throws Exception {
        Map<String, ProfileRequest> profiles = new HashMap<>();
        Map<String, Map<Long, ProgramMatch>> verdicts = new HashMap<>();
        for (var entry : mapper.readTree(DIR.resolve("golden-verdicts.json").toFile()).get("profiles").properties()) {
            ProfileRequest profile = mapper.treeToValue(entry.getValue(), ProfileRequest.class);
            profiles.put(entry.getKey(), profile);
            Map<Long, ProgramMatch> byId = new HashMap<>();
            matchingService.match(profile.toProfile(), null, Integer.MAX_VALUE).items()
                    .forEach(m -> byId.put(m.programId(), m));
            verdicts.put(entry.getKey(), byId);
        }

        String only = System.getProperty("eval.ids");
        List<Callable<Outcome>> tasks = new ArrayList<>();
        for (JsonNode q : mapper.readTree(DIR.resolve("consultation-questions.json").toFile()).get("questions")) {
            if (only != null && !List.of(only.split(",")).contains(q.get("id").asString())) {
                continue;
            }
            String key = q.get("profile").asString();
            tasks.add(() -> run(q, profiles.get(key), verdicts.get(key)));
        }
        List<Outcome> outcomes = new ArrayList<>();
        try (var executor = Executors.newFixedThreadPool(4)) {
            for (var future : executor.invokeAll(tasks)) {
                outcomes.add(future.get());
            }
        }

        StringBuilder out = new StringBuilder();
        for (String split : List.of("TUNE", "TEST")) {
            report(out, split, outcomes.stream().filter(o -> o.is("split", split)).toList());
        }
        outcomes.forEach(o -> detail(out, o));
        System.out.println(out);
        if (System.getProperty("eval.out") != null) {
            Files.writeString(Path.of(System.getProperty("eval.out")), out);
        }
    }

    private Outcome run(JsonNode q, ProfileRequest profile, Map<Long, ProgramMatch> verdicts) {
        String question = q.get("question").asString();
        ChatRequest request = new ChatRequest(profile, question, null);
        if (q.get("mode").asString().equals("ASK")) {
            long programId = q.get("programId").asLong();
            List<Hit> hits = searcher.searchWithin(question, programId);
            return new Outcome(q, null, hit(q, hits), 0, 0, 0, 0, 0, top(hits),
                    chatService.ask(programId, request).orElseThrow());
        }
        Predicate<Long> eligible = id -> verdicts.get(id).verdict() != EligibilityVerdict.INELIGIBLE;
        List<Hit> a = searcher.searchAcross(question, verdicts.keySet());
        List<Hit> b = searcher.searchAcross(question, verdicts.keySet().stream().filter(eligible).toList());
        return new Outcome(q, hit(q, a), hit(q, b),
                (int) programs(a).stream().filter(eligible.negate()).count(), programs(a).size(),
                (int) programs(b).stream().filter(eligible.negate()).count(), programs(b).size(),
                top(a), top(b), chatService.find(request));
    }

    private static List<Long> programs(List<Hit> hits) {
        return hits.stream().map(Hit::programId).distinct().toList();
    }

    private static double top(List<Hit> hits) {
        return hits.isEmpty() ? 0 : hits.getFirst().similarity();
    }

    /** 정답 문장이 든 문단, 또는 정답 공고의 문단이 상위 5개에 있는가. 정답이 없는 질문이면 {@code null} */
    private static Boolean hit(JsonNode q, List<Hit> hits) {
        List<Hit> top = hits.stream().limit(K).toList();
        JsonNode text = q.get("goldText");
        if (text != null && !text.isEmpty()) {
            return text.valueStream().map(t -> EvidenceVerifier.squeeze(t.asString()))
                    .anyMatch(gold -> top.stream().anyMatch(h -> EvidenceVerifier.squeeze(h.content()).contains(gold)));
        }
        JsonNode ids = q.get("goldPrograms");
        if (ids != null && !ids.isEmpty()) {
            return ids.valueStream().map(JsonNode::asLong)
                    .anyMatch(gold -> top.stream().anyMatch(h -> h.programId() == gold));
        }
        return null;
    }

    private void report(StringBuilder out, String split, List<Outcome> all) {
        List<Outcome> find = all.stream().filter(o -> o.is("mode", "FIND")).toList();
        List<Outcome> ask = all.stream().filter(o -> o.is("mode", "ASK")).toList();
        out.append("\n=== ").append(split).append(" (").append(all.size()).append("문항)\n");
        out.append("찾기 hit@5       A ").append(ratio(find, o -> o.hitA() != null, Outcome::hitA))
                .append("  B ").append(ratio(find, o -> o.hitB() != null, Outcome::hitB)).append('\n');
        out.append("찾기 부적격 추천  A ").append(find.stream().mapToInt(Outcome::ineligibleA).sum()).append('/')
                .append(find.stream().mapToInt(Outcome::shownA).sum())
                .append("  B ").append(find.stream().mapToInt(Outcome::ineligibleB).sum()).append('/')
                .append(find.stream().mapToInt(Outcome::shownB).sum())
                .append("  C ").append(find.stream().flatMap(o -> o.response().programs().stream())
                        .filter(p -> p.verdict() == EligibilityVerdict.INELIGIBLE).count()).append('/')
                .append(find.stream().mapToInt(o -> o.response().programs().size()).sum()).append('\n');
        out.append("묻기 hit@5       ").append(ratio(ask, o -> o.hitB() != null, Outcome::hitB)).append('\n');
        Predicate<Outcome> answered = o -> o.response().status() == ChatStatus.ANSWERED;
        out.append("답 있는 질문에 답함   ").append(ratio(all, o -> o.is("kind", "ANSWERABLE"), answered)).append('\n');
        out.append("답 없는 질문을 거절   ").append(ratio(all, o -> o.is("kind", "UNANSWERABLE"),
                o -> o.response().status() == ChatStatus.NO_EVIDENCE)).append('\n');
        out.append("금지 공고를 안 보여줌 ").append(ratio(all, o -> o.is("kind", "LURE") && o.is("mode", "FIND"),
                o -> o.q().get("forbiddenPrograms").valueStream().map(JsonNode::asLong)
                        .noneMatch(id -> programsOf(o).contains(id)))).append('\n');
    }

    private static List<Long> programsOf(Outcome o) {
        return o.response().programs().stream().map(ProgramMatch::programId).toList();
    }

    private static String ratio(List<Outcome> all, Predicate<Outcome> of, Predicate<Outcome> ok) {
        List<Outcome> base = all.stream().filter(of).toList();
        return base.stream().filter(ok).count() + "/" + base.size();
    }

    private static void detail(StringBuilder out, Outcome o) {
        out.append("\n").append(o.q().get("id").asString()).append(' ').append(o.q().get("split").asString()).append(' ')
                .append(o.q().get("kind").asString()).append(' ').append(o.q().get("mode").asString()).append(' ')
                .append(o.q().has("programId") ? o.q().get("programId").asString() + " " : "")
                .append(o.q().get("profile").asString()).append(" | ").append(o.q().get("question").asString())
                .append(String.format("%n  hit A=%s B=%s 유사도 A=%.3f B=%.3f -> %s 공고%s%n", o.hitA(), o.hitB(),
                        o.topA(), o.topB(), o.response().status(), programsOf(o)))
                .append("  답: ").append(o.response().answer().replace('\n', ' ')).append('\n');
        if (o.response().status() == ChatStatus.ANSWERED) {
            o.response().citations().forEach(c -> out.append("  인용[").append(c.chunkId()).append("] ")
                    .append(c.quote().replace('\n', ' ')).append('\n'));
        }
    }
}
