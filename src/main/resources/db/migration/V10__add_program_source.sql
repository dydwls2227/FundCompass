-- 기업마당 하나였던 공고 출처에 온통청년을 더한다.
-- 두 출처의 ID 체계가 다르므로 (출처, 출처 ID) 쌍으로 구분한다.
ALTER TABLE program ADD COLUMN source VARCHAR(20) NOT NULL DEFAULT 'BIZINFO';
ALTER TABLE program RENAME COLUMN pblanc_id TO source_id;
ALTER TABLE program DROP CONSTRAINT uk_program_pblanc_id;
ALTER TABLE program ADD CONSTRAINT uk_program_source UNIQUE (source, source_id);

-- 원본 수정일시를 주지 않는 출처가 있어 내용 해시로 변경을 알아챈다
ALTER TABLE program ADD COLUMN content_hash CHAR(64);
-- 목록에서 마지막으로 본 시각과, 전체 수집에 성공했는데 목록에서 사라진 시각
ALTER TABLE program ADD COLUMN last_seen_at TIMESTAMP(6);
ALTER TABLE program ADD COLUMN withdrawn_at TIMESTAMP(6);

COMMENT ON TABLE  program              IS '지원사업 공고 (출처: 기업마당, 온통청년)';
COMMENT ON COLUMN program.source       IS '공고를 받아온 곳';
COMMENT ON COLUMN program.source_id    IS '출처의 공고 ID. (source, source_id)가 멱등성 키';
COMMENT ON COLUMN program.withdrawn_at IS '출처 목록에서 사라진 시각. 일부 수집 실패로는 기록하지 않는다';

-- 출처가 준 그대로를 남긴다. 변환 규칙을 고쳤을 때 다시 받지 않고 변환할 수 있다
CREATE TABLE source_record (
    program_id BIGINT       PRIMARY KEY REFERENCES program (id) ON DELETE CASCADE,
    payload    JSONB        NOT NULL,
    fetched_at TIMESTAMP(6) NOT NULL
);
COMMENT ON TABLE source_record IS '출처 API 응답 원본 (공고당 최신 1건)';
