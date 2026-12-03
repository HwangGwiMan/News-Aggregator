-- 뉴스를 가져올 곳
create table source
(
    id         bigint generated always as identity primary key,
    name       varchar(100) not null,
    -- 허용 값은 Java enum SourceType과 같아야 한다. (SourceTypeConstraintTest가 검증)
    type       varchar(20)  not null
        constraint source_type_check check (type in ('RSS', 'HTML', 'API')),
    url        text         not null
        constraint source_url_key unique,
    enabled    boolean      not null default true,
    created_at timestamptz  not null default now(),
    updated_at timestamptz  not null default now()
);

-- 수집한 기사
create table item
(
    id            bigint generated always as identity primary key,
    source_id     bigint       not null
        constraint item_source_id_fkey references source (id),
    title         text         not null,
    url           text         not null,
    canonical_url text         not null,
    -- canonical_url의 SHA-256 해시(16진수 64자). 소스와 관계없이 전역으로 중복을 막는다.
    dedup_key     varchar(64)  not null
        constraint item_dedup_key_key unique,
    summary       text,
    author        varchar(200),
    published_at  timestamptz,
    created_at    timestamptz  not null default now(),
    updated_at    timestamptz  not null default now()
);

-- PostgreSQL은 외래 키에 인덱스를 자동으로 만들지 않는다. 소스별 기사 조회용.
create index item_source_id_idx on item (source_id);
