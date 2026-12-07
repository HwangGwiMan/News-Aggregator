-- 소스에 붙이는 라벨 (예: 경제, IT). 기사는 소스를 통해 라벨을 따라간다 (기사에는 저장하지 않음)
--
-- 라벨 표를 따로 두지 않고 (소스, 이름) 쌍만 저장한다. 이름 말고 속성이 없고,
-- 아무 소스도 안 쓰는 라벨을 치우는 일이 생기지 않는다.
-- 정리(공백)·길이(30자)·개수(소스당 10개)·제어 문자 검사는 애플리케이션(domain.SourceLabels)이 한다.
create table source_label
(
    -- on delete cascade: 라벨은 소스에 딸린 값이라 소스와 함께 없어진다. (API는 소스를 지우지 않지만,
    -- 지금 item 외래 키처럼 막으면 소스를 지울 때마다 라벨을 먼저 지워야 한다)
    source_id bigint      not null
        constraint source_label_source_id_fkey references source (id) on delete cascade,
    -- varchar(n)은 문자 수를 센다. 애플리케이션도 코드 포인트 수로 센다.
    label     varchar(30) not null
        constraint source_label_label_check check (label <> ''),
    -- 한 소스에 같은 이름은 한 번. 소스별 라벨을 읽을 때도 이 인덱스를 쓴다.
    constraint source_label_pkey primary key (source_id, label)
);

-- 반대 방향("이 라벨이 붙은 소스"): 기사 목록 라벨 필터, 라벨별 소스 수
create index source_label_label_idx on source_label (label);
