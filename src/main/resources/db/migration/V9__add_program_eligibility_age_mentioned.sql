-- v7부터 나이 조건(age)을 따로 추출한다. 그 전에 저장된 행에는 age가 없는데,
-- 이것을 "공고에 나이 조건이 없음"으로 읽으면 중장년 전용 사업을 청년에게 적격으로 안내한다.
--
-- 전부 다시 추출하면 LLM 호출이 1,447번이다. 원문을 코드로 훑어 나이 문구가 없다고
-- 확인된 공고는 조건 없음으로 확정하고, 있는 공고만 다시 추출한다.
ALTER TABLE program_eligibility
    ADD COLUMN age_mentioned BOOLEAN;

COMMENT ON COLUMN program_eligibility.age_mentioned
    IS '원문에 나이 관련 문구가 있는가. NULL이면 아직 훑지 않음. extraction에 age가 있으면 쓰지 않는다';
