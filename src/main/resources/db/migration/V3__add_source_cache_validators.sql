-- 조건부 요청(If-None-Match / If-Modified-Since)에 쓸 값. 마지막으로 성공한 200 응답의 헤더를 그대로 저장한다.
-- 서버가 문자열을 그대로 비교하는 경우가 있으므로 시각으로 파싱하지 않고 받은 문자열을 보관한다.
-- 길이 상한은 Java의 CacheValidators.MAX_LENGTH와 같아야 한다(그보다 긴 값은 저장하지 않음).
alter table source
    -- 응답의 ETag 헤더 (약한 ETag W/"..." 포함, 따옴표까지 그대로)
    add column etag          varchar(1024),
    -- 응답의 Last-Modified 헤더 (예: Wed, 02 Dec 2026 10:00:00 GMT)
    add column last_modified varchar(1024);
