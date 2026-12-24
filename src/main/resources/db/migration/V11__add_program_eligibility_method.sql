-- 조건을 어떻게 얻었는지. 온통청년은 나이·지역을 API 필드로 주므로 LLM을 거치지 않는다.
-- 화면에서 "공고문 인용"과 "등록 정보"를 구분해 보여주는 데 쓴다.
ALTER TABLE program_eligibility
    ADD COLUMN method VARCHAR(20) NOT NULL DEFAULT 'LLM_DOCUMENT';

-- 추출에 넣은 글(본문+첨부+프롬프트 버전)의 해시. 공고가 바뀐 것만 다시 추출한다.
-- 기존 행은 NULL이고, 그 자체로는 재추출 이유가 되지 않는다.
ALTER TABLE program_eligibility ADD COLUMN input_hash CHAR(64);

-- 출처가 준 값이 비정상인 필드. "0세~0세"를 조건 없음으로 읽지 않기 위해 구분한다.
ALTER TABLE program_eligibility ADD COLUMN invalid_fields VARCHAR(200);

COMMENT ON COLUMN program_eligibility.method         IS 'LLM_DOCUMENT(공고문에서 추출) 또는 API_FIELD(출처 필드 변환)';
COMMENT ON COLUMN program_eligibility.input_hash     IS '추출 입력의 SHA-256';
COMMENT ON COLUMN program_eligibility.invalid_fields IS '출처 값이 비정상인 필드(쉼표 구분). 판정하지 않고 확인필요로 둔다';
