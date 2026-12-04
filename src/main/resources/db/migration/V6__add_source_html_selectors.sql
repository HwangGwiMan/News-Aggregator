-- HTML 소스의 선택자 설정 (CSS 선택자로 기사를 찾는 방법)
--
-- 컬럼을 선택자마다 나누지 않고 jsonb 하나에 담는다. HTML 소스에서만 의미가 있는 값들이고,
-- 선택자 항목이 늘어도 마이그레이션이 필요 없다. 형식은 Java record domain.HtmlSelectors를 JSON으로 바꾼 것이다.
--
-- API가 지금까지 HTML 소스 등록을 거부했으므로 기존 행 중 HTML 소스는 없다. (있으면 아래 제약조건 때문에 실패한다)
alter table source
    add column html_selectors jsonb,
    -- HTML 소스는 반드시 있고, 다른 유형은 없어야 한다. (엔티티 생성자도 같은 규칙을 검사한다)
    add constraint source_html_selectors_check
        check ((type = 'HTML') = (html_selectors is not null)),
    -- 필수 값인 기사 선택자가 문자열로 들어 있는지. 나머지 형식 검사는 애플리케이션이 한다.
    -- coalesce 필수: 키가 없으면 jsonb_typeof가 NULL이고, CHECK는 결과가 NULL이면 통과시킨다(거짓일 때만 거부).
    add constraint source_html_item_selector_check
        check (html_selectors is null
            or coalesce(jsonb_typeof(html_selectors -> 'itemSelector'), 'missing') = 'string');
