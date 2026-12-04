-- 기사 검색(제목/요약 부분 일치, ILIKE '%단어%')용 trigram 인덱스
--
-- 일반 B-tree 인덱스는 앞부분이 고정된 패턴('단어%')에만 쓰인다. 앞에 %가 붙는 부분 일치는
-- 문자열을 3글자 조각(trigram)으로 나눠 GIN 인덱스에 넣어 두는 pg_trgm이어야 인덱스로 찾을 수 있다.
--
-- pg_trgm은 PostgreSQL에 함께 배포되는 확장이고, 13부터 "trusted" 확장이라 슈퍼유저가 아니어도
-- 데이터베이스에 CREATE 권한이 있는 사용자(보통 DB 소유자)가 설치할 수 있다.
create extension if not exists pg_trgm;

-- 한계: 검색어가 2글자 이하면 trigram을 만들 수 없어 인덱스를 못 쓰고 전체를 읽는다.
-- 한국어는 2글자 단어가 많지만, 개인 프로젝트 규모(수십만 건)에서는 수십~수백 ms라 받아들인다.
-- 느려지면 2글자 단위 인덱스(pg_bigm)를 검토한다. 다만 공식 이미지에 없어 이미지를 직접 만들어야 한다.

-- 조건이 (title ilike ? or summary ilike ?)라서 컬럼마다 인덱스를 두면 PostgreSQL이 두 결과를 합쳐(BitmapOr) 쓴다.
create index item_title_trgm_idx on item using gin (title gin_trgm_ops);
create index item_summary_trgm_idx on item using gin (summary gin_trgm_ops);
