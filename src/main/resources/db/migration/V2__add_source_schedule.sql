-- 수집 주기와 실패 기록 (Dispatcher가 사용)
alter table source
    -- 수집 주기(분). 상대 사이트에 너무 자주 요청하지 않도록 최소 5분, 최대 하루.
    -- 허용 범위는 Java의 Source.MIN/MAX_FETCH_INTERVAL_MINUTES와 같아야 한다.
    add column fetch_interval_minutes int         not null default 30
        constraint source_fetch_interval_minutes_check check (fetch_interval_minutes between 5 and 1440),
    -- 다음에 수집할 시각. 기본값 now(): 새로 등록한 소스는 바로 수집 대상이 된다.
    add column next_fetch_at          timestamptz not null default now(),
    -- 마지막으로 수집을 시도한 시각 (성공/실패 무관)
    add column last_fetched_at        timestamptz,
    -- 연속 실패 횟수. 성공하면 0으로 돌아간다. 실패 시 수집 간격을 늘리는 데 쓴다.
    add column consecutive_failures   int         not null default 0,
    -- 마지막 실패 메시지. 성공하면 비운다.
    add column last_error             text;

-- 켜진 소스 중 수집할 때가 된 것을 찾는 쿼리용. 꺼진 소스는 인덱스에 넣지 않는다(부분 인덱스).
create index source_next_fetch_at_idx on source (next_fetch_at) where enabled;
