# 🧭 자금나침반 — 청년 창업자 지원사업 매칭 서비스

<img src="assets/hero.svg" alt="자금나침반 대표 이미지" width="100%">

> 🧭 정부 지원사업은 101개 기관, 429개 사업으로 흩어져 있고, 소상공인이 지원사업에 참여하지 않는 이유 1위가 '있는지 몰랐다'(76.2%)였습니다. 이 통계를 보고 필요한 것은 검색이 아니라 <b>판정</b>이라고 생각했습니다. 나이·지역·창업 단계 같은 정보를 넣으면 각 지원사업의 조건을 충족하는지 근거와 함께 알려 주는 서비스를 기획했습니다. 지금은 청년 창업자까지 대상을 넓혀, 공고문을 근거로 답하는 상담도 제공합니다.

| 🙋 내 역할 | 📈 핵심 성과 | 🧱 설계 원칙 |
| --- | --- | --- |
| 문제 정의부터 수집 파이프라인, DB 설계, 판정 엔진, 공고 상담(RAG), 화면 구현 | 공고 본문 확보율 55% → <b>95.6%</b> (1,447건)<br>판정 조건 <b>4,188개</b> 구조화 | 판정은 규칙 엔진에, 결과는 충족 · 확인필요 · 미충족의 세 가지로. LLM은 읽기와 설명만 |

<b>Stack</b>  `Java 21` `Spring Boot` `Spring AI` `Gemini` `PostgreSQL 17` `pgvector` `Next.js`

---

## 🗺 데이터 파이프라인

<img src="assets/pipeline.svg" alt="데이터 파이프라인" width="100%">

공공 API에서 공고를 모아 본문을 추출하고, LLM이 본문에서 뽑아낸 자격 조건을 원문과 대조해 검증한 뒤 판정 가능한 조건으로 구조화합니다. 창업자 프로필이 들어오면 규칙 엔진이 조건마다 판정해 근거와 함께 돌려줍니다. 온통청년의 창업 정책 439건도 같은 형식으로 저장해, 출처가 달라도 같은 규칙으로 판정합니다.

---

## 🗂 ERD

<img src="assets/erd.svg" alt="ERD" width="100%">

공고(`program`)를 중심으로 첨부 문서, 자격 조건, 벡터, 출처 원본을 연결했습니다. 기업마당과 온통청년은 ID 체계가 달라, 출처와 출처 ID를 묶어 같은 공고인지 구분합니다.

벡터는 용도에 따라 두 테이블로 나눴습니다. `program_embedding`은 공고 목록을 관련 높은 순으로 정렬할 때, `program_chunk`는 상담에서 답의 근거가 될 문단을 찾을 때 씁니다.

---

## 🤖 LLM과 RAG를 쓴 방법

> 🧱 LLM은 공고문을 읽고 설명하는 데만 쓰고, 신청 자격은 규칙 엔진이 판정합니다. LLM이 쓴 내용은 그대로 믿지 않고 코드로 검증합니다.

| LLM이 하는 일 | 검증 방법 |
| --- | --- |
| <b>조건 추출</b>: 공고문 1,447건에서 나이·지역·업력 같은 조건을 JSON으로 뽑기 | 근거 문장을 원문과 대조하고, 다르면 다시 요청 |
| <b>판정 설명</b>: 규칙 엔진의 결과를 쉬운 문장으로 풀기 | 판정은 바꿀 수 없고, 실패해도 판정 결과는 그대로 표시 |
| <b>공고 상담(RAG)</b>: 찾은 문단만 보고 질문에 답하기 | 인용이 원문에 없으면 답변을 버림 |

<b>RAG 구성</b>

1. <b>나누기</b>: 접수 중인 공고 1,116건을 소제목 기준 600자 이하 문단 14,729개로 나누고, 문단마다 공고명과 소제목을 붙였습니다.
2. <b>찾기</b>: 문단과 질문을 768차원 벡터로 바꿔 pgvector로 비교합니다. 신청할 수 없는 공고는 검색 전에 뺍니다.
3. <b>답하기</b>: 관련 문단이 없으면 LLM을 부르지 않고 "찾지 못했다"고 답합니다. 있으면 답변과 인용을 함께 만듭니다.
4. <b>확인하기</b>: 인용이 원문에 글자 그대로 있을 때만 답변을 보여줍니다.

---

## 🖥 로컬 실행과 응답 화면

### 실행 환경

| 구분 | 환경 |
| --- | --- |
| 장비 | MacBook (Apple M2, 메모리 16GB) |
| 백엔드 | Java 21, Spring Boot 4.1 — `localhost:8080` |
| 프론트엔드 | Node.js 24, Next.js 16 — `localhost:3000` |
| 데이터베이스 | Docker, PostgreSQL 17 + pgvector — `localhost:5432` |

```bash
# 1. 환경 변수 준비 (GEMINI_API_KEY가 비어 있으면 앱이 시작되지 않습니다)
cp .env.example .env

# 2. DB와 백엔드 실행 (테이블은 Flyway가 자동으로 만듭니다)
docker compose up -d
./gradlew bootRun

# 3. 다른 터미널에서 프론트엔드 실행
cd frontend
npm install
BACKEND_ORIGIN=http://localhost:8080 npm run dev
```

처음 실행하면 DB가 비어 있어 공고가 나오지 않습니다. 아래 화면은 공고를 수집하고 조건을 추출해 둔 로컬 DB로 실행한 결과입니다.

### 응답 화면

경기도 용인시에 사는 만 27세 예비창업자를 가정했습니다.

<b>1. 정보 입력</b>: 모르는 항목은 비워 둘 수 있고, 입력한 정보는 서버에 저장하지 않습니다.

<img src="assets/screen-input.png" alt="정보 입력 화면" width="100%">

<b>2. 매칭 결과</b>: 접수 중인 공고 1,116건 중 조건을 추출한 1,067건을 신청 가능 7건, 확인 필요 141건, 신청 불가 919건으로 나눴습니다. 로컬에서 50번 요청했을 때 응답 시간 중앙값은 110ms입니다.

<img src="assets/screen-results.png" alt="매칭 결과 화면" width="100%">

<b>3. 조건별 판정</b>: 어떤 조건이 왜 맞지 않는지 공고문의 문장과 함께 보여줍니다.

<img src="assets/screen-detail.png" alt="조건별 판정 화면" width="100%">

<b>4. 공고 상담(RAG)</b>: 신청할 수 있는지 판정한 결과를 답변과 함께 보여주고, 근거로 쓴 공고문도 펼쳐 볼 수 있습니다.

<img src="assets/screen-chat.png" alt="공고 상담 화면" width="100%">

### API 응답

3번 화면의 실제 응답입니다. 주요 항목만 옮겼습니다.

```bash
curl -X POST http://localhost:8080/api/matches/1257 \
  -H 'Content-Type: application/json' \
  -d '{"birthYearMonth":"1999-05","founderStage":"PRE_FOUNDER","province":"경기도","city":"용인시","businessTypes":["예비창업자"]}'
```

```json
{
  "programId": 1257,
  "name": "[경기] 성남시 2026년 창업기업 상시 멘토링 참여자(멘티) 모집 공고",
  "verdict": "INELIGIBLE",
  "conditions": [
    {
      "label": "지역",
      "verdict": "VIOLATED",
      "requirement": "경기도 성남시",
      "actual": "경기도 용인시",
      "evidence": "○ 지원대상 : 예비창업자(성남시 거주자만 해당) 및 창업 7년 이내 기업(성남시 소재)"
    },
    {
      "label": "사업자 유형",
      "verdict": "SATISFIED",
      "requirement": "예비창업자, 창업기업",
      "actual": "예비창업자",
      "evidence": "○ 지원대상 : 예비창업자(성남시 거주자만 해당) 및 창업 7년 이내 기업(성남시 소재)"
    }
  ]
}
```

---

## 🔍 문제 해결 과정

### 1. 가장 먼저 부딪힌 문제는 데이터

> ❓ 공공 API에서 공고 1,514건을 수집했지만, PDF만 파싱하던 초기에는 본문 확보율이 55%에 그쳤습니다.

원인을 추적해 보니 공고의 상당수가 HWP 파일이었습니다. HWP 파서를 추가해 본문 확보율을 95.6%(1,447건)까지 올렸습니다. 본문에서 뽑아낸 자격 조건은 원문과 대조하는 검증을 거쳐 정확도를 관리했습니다.

<img src="assets/coverage.svg" alt="공고 본문 확보율 개선" width="100%">

### 2. 판정을 누구에게 맡길 것인가

<img src="assets/logic.svg" alt="판정 방식" width="100%">

LLM은 유연하지만, 같은 입력에 같은 답을 낸다는 보장이 없고 근거를 추적하기 어렵습니다. 그래서 판정은 규칙 엔진에 맡겨 근거가 코드로 추적되고 다시 재현되도록 했습니다.

| 기준 | LLM | 규칙 엔진 (선택) |
| --- | --- | --- |
| 유연성 | 높음 | 조건을 미리 구조화해야 함 |
| 같은 입력 → 같은 답 | 보장되지 않음 | 보장 |
| 판정 근거 | 추적하기 어려움 | 코드로 추적·재현 |

결과도 충족·미충족 두 가지가 아니라 <b>'확인필요'를 더한 세 가지</b>로 설계했습니다. 공고에는 기계가 판단할 수 없는 조건이 반드시 섞여 있어서, 둘 중 하나로 밀어 넣으면 틀린 답이 나오기 때문입니다.

### 3. 벡터 DB를 따로 두지 않은 이유

저장소는 벡터 DB를 따로 두지 않고 PostgreSQL에 pgvector를 붙여, 정형 조건과 벡터 검색을 하나의 DB에서 처리했습니다.

> ✅ 판정 조건 4,188개를 구조화해, 창업자 프로필만 넣으면 충족·미충족 항목이 근거와 함께 나오는 구조를 완성했습니다.

### 4. 규칙을 고치면 정말 좋아지는가

> ❓ 규칙을 고쳐도 나아졌는지 확인할 방법이 없었습니다. 정답표를 만들어 재 보니, 신청할 수 있는데 "안 된다"고 답한 경우가 6건 있었습니다.

공고 20건과 가상 창업자 5명을 짝지어 100쌍의 정답표를 만들고, 고칠 때마다 다시 채점했습니다. 가장 줄이고 싶었던 것은 <b>틀린 부적격</b>입니다. 사용자가 기회를 잃고도 그 사실을 알 수 없기 때문입니다.

원인은 규모(소상공인), 법적 형태(법인), 창업 단계(예비창업자)를 한 줄로 비교한 데 있었습니다. 종류별로 나눠 비교하고, 나이와 창업 단계를 판정 조건에 추가했습니다.

| 100쌍 기준 | 처음 | 개선 후 |
| --- | --- | --- |
| 정답과 일치 | 67 | <b>82</b> |
| 틀린 부적격 | 6 | <b>0</b> |

### 5. RAG: 비슷한 공고가 신청할 수 있는 공고는 아니다

공고문을 근거로 답하는 상담(RAG)을 만들면서, 질문과 비슷한 문단을 찾는 것만으로는 부족하다는 것을 알았습니다. 유사도만으로 찾은 공고 67건 중 <b>40건</b>이 규칙 엔진 기준으로 신청할 수 없는 공고였습니다.

<img src="assets/rag.svg" alt="RAG 검색 순서" width="100%">

그래서 순서를 바꿨습니다. 규칙 엔진이 신청할 수 없는 공고를 먼저 빼고, 남은 공고 안에서만 근거를 찾습니다. LLM이 쓴 인용은 원문과 글자 단위로 대조하고, 하나도 맞지 않으면 답변을 버리고 원문만 보여줍니다.

> ✅ 질문 50개로 확인했을 때, 신청할 수 없는 공고는 검색 결과에서 모두 빠졌습니다. 정답 공고는 유사도만 쓸 때와 같이 8개 질문 모두 상위 5개 안에 있었습니다.

### 남은 과제

- 업종은 아직 자동으로 판정하지 않아, 업종 조건이 있는 공고는 확인필요로 안내합니다.
- 공고문 임베딩은 일부만 끝나, 전체 공고로 넓히고 있습니다.
- 아직 배포 전이며 로컬 환경에서 동작을 확인했습니다.

---

## 💻 코드로 보기

<details>
<summary>📝 <b>EligibilityBatchService</b></summary>

LLM이 뽑은 조건의 근거를 원문과 대조하고, 다른 항목이 있으면 어느 항목인지 알려 주며 한 번 더 묻습니다. 두 답 중 원문과 더 잘 맞는 쪽을 씁니다.

```java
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
```

</details>

<details>
<summary>⚖️ <b>MatchResult</b></summary>

조건별 결과를 모아 최종 판정을 내립니다. LLM을 부르지 않으므로 같은 입력에는 항상 같은 답이 나옵니다. 확인할 조건이 남아 있으면 적격이라고 말하지 않습니다.

```java
boolean hasViolation = conditions.stream()
        .anyMatch(c -> c.verdict() == ConditionVerdict.VIOLATED);
boolean hasBlocker = conditions.stream().anyMatch(ConditionResult::blocksEligibility)
        || (checkItems != null && checkItems.stream().anyMatch(CheckItem::mustHave));
boolean hasSatisfied = conditions.stream()
        .anyMatch(c -> c.verdict() == ConditionVerdict.SATISFIED);

EligibilityVerdict verdict;
if (hasViolation) {
    verdict = EligibilityVerdict.INELIGIBLE;
} else if (hasBlocker || !hasSatisfied) {
    // 충족이 하나도 없으면 "전부 미상"이므로 적격이라고 말할 근거가 없다
    verdict = EligibilityVerdict.NEEDS_REVIEW;
} else {
    verdict = EligibilityVerdict.ELIGIBLE;
}
```

</details>

<details>
<summary>✂️ <b>TextChunker</b></summary>

글자 수로만 자르면 "제출 서류" 같은 소제목과 그 내용이 갈라집니다. 그래서 소제목에서 먼저 자르고, 600자를 넘을 때만 더 자릅니다. 반복문의 핵심만 옮겼습니다.

```java
// 신청서 양식이 시작되면 멈춘다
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
    // … 겹침 때문에 다시 넘치는 경우의 처리 생략
}
```

</details>

<details>
<summary>🚧 <b>ChatService.find</b></summary>

RAG의 순서가 곧 안전장치입니다. 신청할 수 없는 공고를 먼저 빼고, 남은 공고 안에서만 찾습니다. 관련 문단이 없으면 LLM을 부르지 않습니다.

```java
// 후보가 없을 때와 검색 오류 처리, 로그 코드는 생략
MatchResponse matched = matchingService.match(profile, null, Integer.MAX_VALUE);
Map<Long, ProgramMatch> candidates = matched.items().stream()
        .filter(m -> m.verdict() != EligibilityVerdict.INELIGIBLE)
        .collect(Collectors.toMap(ProgramMatch::programId, Function.identity()));

List<Hit> hits = searcher.searchAcross(searchText(request), candidates.keySet());
Double top = hits.isEmpty() ? null : hits.getFirst().similarity();
List<Hit> relevant = hits.stream().filter(h -> h.similarity() >= properties.minSimilarity()).toList();
if (relevant.isEmpty()) {
    return done(started, candidates.size(), top, 0, ChatResponse.notice(ChatStatus.NO_EVIDENCE,
            NOT_FOUND, matched.asOf()));
}
return answer(started, request, candidates, relevant, List.of(), top, NOT_FOUND, matched.asOf());
```

</details>

<details>
<summary>🔎 <b>ChunkRepository</b></summary>

판정을 통과한 공고 번호를 조건으로 넣어, 그 안에서만 코사인 거리로 비교합니다. 공고 데이터와 벡터가 같은 PostgreSQL에 있어 벡터 DB를 따로 운영하지 않아도 됩니다.

```sql
SELECT id, program_id, heading, content, 1 - (embedding <=> ?::vector) AS similarity
  FROM program_chunk
 WHERE program_id = ANY (?) AND embedding IS NOT NULL
 ORDER BY embedding <=> ?::vector LIMIT ?
```

</details>

<details>
<summary>✅ <b>ChatService.verify</b></summary>

LLM이 답변과 함께 낸 인용이, 이번에 건네준 문단에 실제로 있는 문장인지 확인합니다. 남는 인용이 하나도 없으면 답변을 버리고 원문만 보여줍니다.

```java
List<Citation> result = new ArrayList<>();
for (Quote quote : quotes) {
    Source source = quote == null || quote.chunkId() == null ? null : byId.get(quote.chunkId());
    if (source == null || !EvidenceVerifier.verify(quote.quote(), source.content()).allMatched()) {
        continue;
    }
    long programId = programOf.getOrDefault(source.chunkId(), matches.keySet().iterator().next());
    result.add(new Citation(source.chunkId(), programId, source.programName(), source.heading(),
            quote.quote().strip()));
}
return result.stream().distinct().toList();
```

</details>

---

## 🔗 링크

- GitHub — [dydwls2227/FundCompass](https://github.com/dydwls2227/FundCompass)
