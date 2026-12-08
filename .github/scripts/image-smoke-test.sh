#!/usr/bin/env bash
# 운영 compose로 띄운 스택에 실제로 요청해 본다 (CI image job, 규칙은 CLAUDE.md "CI").
# 테스트가 모두 통과해도 이미지가 제대로 뜨지 않는 경우를 잡는다: 화면 파일이 이미지에 빠짐, compose의 환경변수가
# Spring 설정으로 이어지지 않음(계정 이름 오타 등), Caddy → 앱 연결.
#
# 사용: image-smoke-test.sh <https 주소> <아이디> <비밀번호> [http 주소]
#   예: image-smoke-test.sh https://localhost ci test-password   (http 주소를 빼면 https 주소의 scheme만 바꾼 것)
# Caddy가 SITE_ADDRESS=localhost로 자체 인증서를 쓰므로 인증서 검사는 끈다(-k).
set -euo pipefail

BASE="${1:?주소}"
USERNAME="${2:?아이디}"
PASSWORD="${3:?비밀번호}"
HTTP_BASE="${4:-${BASE/https:/http:}}"

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
JAR="$WORK/cookies"
BODY="$WORK/body"
HEADERS="$WORK/headers"
failures=0

# 요청 하나: 상태 코드를 돌려주고 본문·헤더는 파일에 남긴다. 프록시 환경변수가 있어도 localhost로 바로 간다
request() {
    curl -sk --noproxy '*' -b "$JAR" -c "$JAR" -o "$BODY" -D "$HEADERS" -w '%{http_code}' "$@"
}

check() { # 설명, 기대, 실제
    if [ "$2" = "$3" ]; then
        echo "ok   $1"
    else
        echo "FAIL $1: 기대 $2, 실제 $3"
        echo "     응답 본문: $(head -c 300 "$BODY" 2>/dev/null)"
        failures=$((failures + 1))
    fi
}

header() { # 이름 → 값 (대소문자 무시, 마지막 줄바꿈 제거). 없으면 빈 값
    { grep -i "^$1:" "$HEADERS" 2>/dev/null || true; } | head -1 | cut -d' ' -f2- | tr -d '\r'
}

cookie() { # 쿠키 파일에서 값. 없으면 빈 값
    awk -v n="$1" '$6 == n { print $7 }' "$JAR" 2>/dev/null || true
}

# --- 화면 ---
check "http는 https로 보냄" 308 "$(request "$HTTP_BASE/")"

check "화면 첫 페이지" 200 "$(request "$BASE/")"
check "화면 첫 페이지가 빌드된 index.html" yes "$(grep -q '<div id="app">' "$BODY" && grep -q '/assets/' "$BODY" && echo yes || echo no)"
# 못 찾아도 멈추지 않고 아래에서 실패로 센다 (set -e + pipefail이면 grep이 못 찾을 때 여기서 끝나 버림)
asset="$(grep -o '/assets/[^"]*\.js' "$BODY" 2>/dev/null | head -1 || true)"

check "화면 주소(SPA fallback)" 200 "$(request "$BASE/sources")"
check "화면 주소가 index.html" yes "$(grep -q '<div id="app">' "$BODY" && echo yes || echo no)"

if [ -n "$asset" ]; then
    check "화면 스크립트 ($asset)" 200 "$(request "$BASE$asset")"
    check "화면 스크립트는 오래 캐시" yes "$(header Cache-Control | grep -q immutable && echo yes || echo no)"
else
    check "index.html에 /assets/ 스크립트가 있음" yes no
fi

check "health" 200 "$(request "$BASE/actuator/health")"

# --- API와 로그인 (compose의 AUTH_* → Spring auth.* 연결 확인) ---
check "로그인 전 /api/auth/me" 401 "$(request "$BASE/api/auth/me")"
check "오류는 ProblemDetail" yes "$(header Content-Type | grep -q 'application/problem+json' && echo yes || echo no)"
token="$(cookie XSRF-TOKEN)"
check "CSRF 토큰 쿠키를 받음" yes "$([ -n "$token" ] && echo yes || echo no)"

check "로그인" 204 "$(request -H "X-XSRF-TOKEN: $token" -H 'Content-Type: application/json' \
    --data "{\"username\":\"$USERNAME\",\"password\":\"$PASSWORD\"}" "$BASE/api/auth/login")"
check "세션 쿠키는 Secure (https 뒤)" yes "$(grep -i '^set-cookie: JSESSIONID=' "$HEADERS" | grep -qi 'secure' && echo yes || echo no)"

check "로그인 뒤 /api/auth/me" 200 "$(request "$BASE/api/auth/me")"
check "로그인한 아이디" yes "$(grep -q "\"username\":\"$USERNAME\"" "$BODY" && echo yes || echo no)"
check "로그인 뒤 API (DB 연결)" 200 "$(request "$BASE/api/sources")"

if [ "$failures" -gt 0 ]; then
    echo "$failures개 실패"
    exit 1
fi
echo "모두 통과"
