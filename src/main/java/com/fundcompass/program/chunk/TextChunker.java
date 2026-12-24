package com.fundcompass.program.chunk;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 공고문을 검색할 문단으로 나눈다.
 *
 * <p>글자 수로만 자르면 "제출서류" 제목과 그 목록이 다른 문단으로 갈라진다.
 * 그래서 소제목에서 먼저 나누고, 너무 길 때만 글자 수로 나눈다. 그때는 앞 문단의 끝을
 * 조금 겹쳐 문장이 중간에 끊겨도 한쪽에는 온전히 남게 한다.
 */
public final class TextChunker {

    static final int MAX_CHARS = 600;
    static final int OVERLAP = 100;
    /** 소제목을 만나도 이보다 짧으면 이어 붙인다. 한 줄짜리 문단은 검색에 도움이 되지 않는다 */
    private static final int MIN_CHARS = 200;
    private static final int MAX_HEADING = 60;

    private static final Pattern HEADING = Pattern.compile(
            "^\\s*([□■◆▣◈●▶]|[ⅠⅡⅢⅣⅤⅥⅦⅧⅨⅩ]|\\d{1,2}\\s*[.)]\\s|제\\s*\\d+\\s*조|【|\\[(?!\\s*\\])).*");

    /** 여기부터는 빈칸을 채우는 신청서 양식이다 */
    private static final Pattern FORM_START = Pattern.compile(
            "^[\\s\\[<【(『「]*(붙임|서식|별지|별첨|첨부)\\s*(제\\s*)?\\d.{0,40}$");
    /** 앞쪽에 나오는 "[붙임 1] 참고"는 양식의 시작이 아니다 */
    private static final int FORM_MIN_POSITION = 1_500;

    /** @param start 원문에서의 시작 위치 */
    public record Chunk(String heading, String content, int start, int end) {}

    public static List<Chunk> split(String text) {
        List<Chunk> chunks = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return chunks;
        }
        String heading = null;
        int start = 0;
        int position = 0;
        while (position < text.length()) {
            int newline = text.indexOf('\n', position);
            int lineEnd = newline < 0 ? text.length() : newline + 1;
            String line = text.substring(position, lineEnd);

            if (position >= FORM_MIN_POSITION && FORM_START.matcher(line.strip()).matches()) {
                break;
            }
            boolean isHeading = line.strip().length() <= MAX_HEADING && HEADING.matcher(line.strip()).matches();
            if (isHeading && position - start >= MIN_CHARS) {
                add(chunks, heading, text, start, position);
                start = position;
            }
            // 한 줄이 통째로 긴 경우(표가 한 줄로 뽑힌 문서)도 잘라 낸다
            while (lineEnd - start > MAX_CHARS) {
                int cut = position - start >= MIN_CHARS ? position : start + MAX_CHARS;
                add(chunks, heading, text, start, cut);
                start = cut == position ? overlapStart(text, start, cut) : cut - OVERLAP;
                if (lineEnd - start > MAX_CHARS && position - start < MIN_CHARS && cut == position) {
                    start = position;      // 겹침 때문에 다시 넘치면 겹치지 않는다
                }
            }
            if (isHeading) {
                heading = line.strip();
            }
            position = lineEnd;
        }
        add(chunks, heading, text, start, Math.min(position, text.length()));
        return chunks;
    }

    /** 겹칠 부분을 줄 처음에 맞춘다 */
    private static int overlapStart(String text, int from, int cut) {
        int newline = text.indexOf('\n', Math.max(from + 1, cut - OVERLAP));
        return newline < 0 || newline + 1 >= cut ? cut : newline + 1;
    }

    private static void add(List<Chunk> chunks, String heading, String text, int start, int end) {
        String content = text.substring(start, end).strip();
        if (!content.isEmpty() && !isBlankForm(content)) {
            // 문단 첫 줄이 소제목이면 그것이 이 문단의 제목이다
            String first = content.lines().findFirst().orElse("").strip();
            String own = first.length() <= MAX_HEADING && HEADING.matcher(first).matches() ? first : heading;
            chunks.add(new Chunk(own, content, start, end));
        }
    }

    /** 글자가 거의 없고 기호와 빈칸뿐인 문단. 목차의 점선도 여기에 걸린다 */
    private static boolean isBlankForm(String content) {
        String dense = content.replaceAll("\\s", "");
        long letters = dense.codePoints().filter(Character::isLetterOrDigit).count();
        return letters < 20 || letters < dense.length() * 0.5;
    }

    private TextChunker() {
    }
}
