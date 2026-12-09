-- 새 소스의 첫 수집 시각을 DB now()가 아니라 앱이 정한다 (#96).
--
-- 수집 대상은 앱의 Clock으로 고르는데(next_fetch_at <= 앱 시각), 첫 값을 DB 시계로 정하면 두 시계가 어긋날 때
-- (Docker Desktop처럼 DB가 다른 VM에서 돌 때) 방금 등록한 소스가 "아직 때가 아님"이 된다. 일정에 쓰는 시각은
-- 모두 앱 시계 하나로 정한다. 기본값을 남겨 두면 값을 빠뜨린 INSERT가 조용히 DB 시계로 채워지므로 지워서 바로 드러나게 한다.
-- 이미 있는 행의 값은 바뀌지 않는다.
alter table source
    alter column next_fetch_at drop default;
