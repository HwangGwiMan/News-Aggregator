-- 기사 목록 조회용 표시 시각과 인덱스
alter table item
    -- 화면에서 정렬·표시하는 시각: 발행 시각, 없으면 수집 시각.
    -- 규칙을 DB 한 곳에만 두려고 생성 컬럼으로 만든다. 쿼리는 이 컬럼만 쓰면 되고 인덱스도 그대로 탄다.
    -- STORED 필수: PostgreSQL 18부터 생성 컬럼의 기본값이 VIRTUAL(읽을 때 계산)인데, VIRTUAL에는 인덱스를 걸 수 없다.
    -- created_at이 not null이므로 결과도 항상 값이 있다.
    add column display_at timestamptz not null
        generated always as (coalesce(published_at, created_at)) stored;

-- 전체 목록: order by display_at desc, id desc + 커서 조건 (display_at, id) < (?, ?)
-- 같은 수집분은 created_at이 같아서 display_at 동률이 흔하므로 id까지 넣어 순서를 하나로 정한다.
create index item_display_at_id_idx on item (display_at desc, id desc);

-- 소스별 목록: where source_id = ? 다음 같은 순서.
-- 맨 앞 컬럼이 source_id라서 외래 키 조회(소스별 기사 찾기)도 이 인덱스로 충분하므로 V1의 단일 인덱스는 지운다.
create index item_source_id_display_at_id_idx on item (source_id, display_at desc, id desc);
drop index item_source_id_idx;
