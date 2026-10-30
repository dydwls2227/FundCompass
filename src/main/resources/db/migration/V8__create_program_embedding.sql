-- F6 의미 기반 랭킹. 판정(F4)과 무관하다 — 적격·확인필요 공고의 "순서"만 정한다.
--
-- 별도 벡터 DB를 두지 않고 pgvector 로 같은 DB에 둔다.
--   1) 판정 결과(공고 ID 목록)와 유사도를 쿼리 하나로 결합할 수 있다
--   2) 공고가 추가·삭제될 때 두 저장소를 동기화할 필요가 없다 (FK CASCADE)
--   3) 공고 1,500건 규모에 전용 벡터 DB는 운영 부담만 늘린다
CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE program_embedding (
    program_id   BIGINT       PRIMARY KEY,
    embedding    vector(768)  NOT NULL,
    model_id     VARCHAR(50)  NOT NULL,
    content_hash CHAR(64)     NOT NULL,
    embedded_at  TIMESTAMP(6) NOT NULL,

    CONSTRAINT fk_program_embedding_program
        FOREIGN KEY (program_id) REFERENCES program (id) ON DELETE CASCADE
);

-- 코사인 거리(<=>) 용 HNSW 인덱스. 판정 후보 안에서만 비교할 때는 순차 비교가 되지만,
-- 공고 전체에서 "니즈와 가까운 공고"를 찾는 질의(top-k)에는 이 인덱스가 쓰인다.
CREATE INDEX idx_program_embedding_hnsw
    ON program_embedding USING hnsw (embedding vector_cosine_ops);

COMMENT ON TABLE  program_embedding              IS '공고 임베딩 (F6 의미 기반 랭킹). 판정에는 쓰지 않는다';
COMMENT ON COLUMN program_embedding.embedding    IS 'Gemini 임베딩 (RETRIEVAL_DOCUMENT, 768차원)';
COMMENT ON COLUMN program_embedding.content_hash IS '임베딩한 텍스트+모델+차원의 SHA-256. 같으면 다시 계산하지 않는다';
