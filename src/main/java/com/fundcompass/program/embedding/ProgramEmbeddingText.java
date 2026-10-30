package com.fundcompass.program.embedding;

import com.fundcompass.program.domain.Program;
import org.springframework.web.util.HtmlUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * 공고 하나를 임베딩할 텍스트로 만든다.
 *
 * <p><b>무엇을 넣는가가 랭킹 품질을 정한다.</b> 사용자의 니즈("인테리어 자금", "온라인 판로")는
 * 자격요건이 아니라 <b>지원 내용</b>과 맞닿는다. 그래서 첨부 공고문 전체(자격요건·서식이 섞인
 * 수천 자)가 아니라 공고명·분야·해시태그·사업개요만 넣는다. 첨부 본문을 넣으면 "신청서",
 * "제출서류" 같은 공통 어휘가 벡터를 지배해 공고끼리 구분되지 않는다.
 */
public final class ProgramEmbeddingText {

    /** 사업개요가 길어도 앞부분에 핵심이 있다. 토큰 비용과 희석을 함께 막는다 */
    static final int MAX_CHARS = 2_000;

    private static final Pattern HTML_TAG = Pattern.compile("<[^>]+>");
    private static final Pattern SPACES = Pattern.compile("\\s{2,}");

    public static String of(Program program) {
        StringBuilder sb = new StringBuilder();
        line(sb, "공고명", program.getName());
        line(sb, "분야", join(program.getFieldLarge(), program.getFieldMiddle()));
        line(sb, "지원대상", program.getTargetName());
        line(sb, "해시태그", program.getHashtags());
        line(sb, "소관기관", program.getSupervisingInstitution());
        line(sb, "사업개요", stripHtml(program.getSummaryHtml()));
        String text = sb.toString().trim();
        return text.length() > MAX_CHARS ? text.substring(0, MAX_CHARS) : text;
    }

    /**
     * 텍스트·모델·차원이 하나라도 바뀌면 다시 임베딩해야 한다.
     * 셋을 함께 해시해 두면 "무엇으로 만든 벡터인지"가 섞이지 않는다
     * (추출의 PROMPT_VERSION과 같은 이유).
     */
    public static String hash(String text, String model, int dimensions) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest((model + "|" + dimensions + "|" + text)
                    .getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void line(StringBuilder sb, String label, String value) {
        if (value != null && !value.isBlank()) {
            sb.append(label).append(": ").append(value.trim()).append('\n');
        }
    }

    private static String join(String a, String b) {
        if (a == null || a.isBlank()) {
            return b;
        }
        return (b == null || b.isBlank()) ? a : a + " > " + b;
    }

    static String stripHtml(String html) {
        if (html == null || html.isBlank()) {
            return null;
        }
        String text = HTML_TAG.matcher(html).replaceAll(" ");
        text = HtmlUtils.htmlUnescape(text).replace(' ', ' ');
        return SPACES.matcher(text).replaceAll(" ").trim();
    }

    private ProgramEmbeddingText() {
    }
}
