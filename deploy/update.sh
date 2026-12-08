#!/bin/sh
# 운영 갱신: 새 코드와 기반 이미지의 보안 패치를 함께 반영한다. 순서와 이유는 CLAUDE.md "배포".
# 사용 (서버의 저장소 루트에서): git pull && sh deploy/update.sh
#   git pull을 이 스크립트 안에 두지 않는다: 실행 중인 스크립트 파일이 바뀌면 sh가 바뀐 내용을 이어서 읽을 수 있다
# 처음 배포할 때는 쓰지 않는다 (백업할 DB가 아직 없음). 처음은 CLAUDE.md의 배포 순서대로 up -d --build
set -eu

cd "$(dirname "$0")/.."
compose() { docker compose -f deploy/compose.yaml "$@"; }

# 1. 백업 한 번: 새 마이그레이션이 잘못돼도 되돌릴 수 있게. 실패하면(backup 서비스가 안 돎 등) 갱신하지 않는다
echo "== 백업"
compose exec -T backup sh /backup.sh once

# 2. 앱 이미지를 기반 이미지(JRE 등)의 최신으로 빌드한다. 지금 Dockerfile은 첫 줄의 syntax 지시 덕에 --pull 없이도
#    레지스트리를 다시 보지만, BuildKit 구현에 기댄 동작이라 명시한다 (syntax 줄이 없으면 서버에 받아 둔 옛 이미지를 씀.
#    up --build --pull always도 빌드의 기반 이미지에는 적용되지 않는다. 둘 다 Docker로 확인)
echo "== 앱 이미지 빌드 (기반 이미지 새로 받음)"
compose build --pull

# 3. Caddy·PostgreSQL 이미지 새로 받기 (태그 안의 패치. 앱처럼 빌드하는 서비스는 건너뜀)
echo "== Caddy·PostgreSQL 이미지 받기"
compose pull

# 4. 바뀐 서비스만 다시 만든다. 빌드·받기가 끝난 뒤라 멈추는 시간은 여기서만.
#    app·backup이 healthy가 될 때까지 기다리고, 시작하지 못하면 실패로 끝난다 (그때는 로그를 볼 것)
echo "== 다시 띄우기"
compose up -d --wait --wait-timeout 180

# 5. 갈아 끼운 옛 이미지(이름 없는 이미지)를 지운다. 두지 않으면 갱신할 때마다 디스크에 쌓인다.
#    이름 없는 이미지만 지우므로 쓰는 이미지와 빌드 캐시(의존성)는 남는다
echo "== 옛 이미지 정리"
docker image prune -f

compose ps
