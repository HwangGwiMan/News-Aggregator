-- 기사 즐겨찾기: 나중에 다시 볼 기사 표시. 쓰는 사람이 한 명이라 사용자 열이 없다.
--
-- item에 컬럼을 더하지 않고 표를 따로 둔다. 수집 파이프라인의 저장(insert ... on conflict (dedup_key))이
-- 즐겨찾기와 얽히지 않고, 나중에 기사를 지울 때 "즐겨찾기 표에 있는가"로 남길 기사를 가릴 수 있다.
create table item_bookmark
(
    -- 기본 키가 곧 "기사 하나에 즐겨찾기 하나"이고, 전체 목록의 left join(기사 id로 찾기)도 이 인덱스를 쓴다.
    -- on delete cascade: 기사가 지워지면 즐겨찾기도 의미가 없다. (기사 삭제를 설계할 때 즐겨찾기한 기사는
    -- 삭제 대상에서 빼는 것이 기준이고, 이것은 그 밖의 경로로 지울 때 외래 키에 막히지 않게 하는 것)
    item_id    bigint      not null
        constraint item_bookmark_pkey primary key
        constraint item_bookmark_item_id_fkey references item (id) on delete cascade,
    -- 기사의 표시 시각(item.display_at)을 즐겨찾기할 때 복사해 둔다. "즐겨찾기만" 목록을 이 표의 인덱스 순서로
    -- 읽기 위해서다. item 쪽 인덱스로 읽으면, 즐겨찾기가 수천 개이고 모두 오래된 기사일 때(오래 쓰면 자연히 그렇게
    -- 된다) 플래너가 최신순 인덱스를 따라 기사 거의 전체를 읽는다(20만 건에서 약 90ms. 이 표로 읽으면 0.1ms).
    -- 기사는 저장한 뒤 바뀌지 않으므로(중복이면 기존 행을 그대로 둔다) 복사한 값이 어긋나지 않는다.
    display_at timestamptz not null,
    -- 즐겨찾기한 시각. 지금 API는 내보내지 않지만, 나중에 "즐겨찾기한 순서"가 필요하면 쓴다
    created_at timestamptz not null
);

-- "즐겨찾기만" 목록: 기사 목록과 같은 순서(표시 시각, 같으면 id 내림차순)와 keyset 조건을 이 인덱스로 처리한다
create index item_bookmark_display_at_item_id_idx on item_bookmark (display_at desc, item_id desc);
