#!/bin/sh
# DB 백업: pg_dump(custom 형식, 압축됨)를 /backups(서버의 deploy/backups)에 떠서 최근 BACKUP_KEEP개만 남긴다.
# compose의 backup 서비스가 시작할 때 한 번, 그 뒤 BACKUP_INTERVAL_SECONDS마다 돌린다.
# 지금 한 번만 뜨기 (갱신 전 등): docker compose -f deploy/compose.yaml exec backup sh /backup.sh once
# 접속 정보는 환경변수 PGHOST/PGUSER/PGDATABASE/PGPASSWORD (compose가 넣음). 복원은 CLAUDE.md "배포"
set -eu

KEEP="${BACKUP_KEEP:-7}"
INTERVAL="${BACKUP_INTERVAL_SECONDS:-86400}"
DIR=/backups
# DB 내용이라 만든 사용자(root)만 읽게
umask 077

backup_once() {
    name="news_aggregator-$(date -u +%Y%m%dT%H%M%SZ).dump"
    # 다른 이름으로 다 쓴 뒤에 바꾼다: 덤프 도중 실패하거나 꺼져도 반쯤 쓴 파일이 백업처럼 보이지 않게
    if pg_dump --format=custom --file="$DIR/.partial-$name"; then
        mv "$DIR/.partial-$name" "$DIR/$name"
        echo "백업 완료: $name ($(du -h "$DIR/$name" | cut -f1))"
        # 새 백업이 생긴 뒤에만 지운다: 덤프가 계속 실패해도 옛 백업은 남는다.
        # 이름에 UTC 시각이 들어 있어 이름순 = 시간순
        ls -1 "$DIR"/news_aggregator-*.dump | sort -r | tail -n +$((KEEP + 1)) | while read -r old; do
            rm -f -- "$old"
            echo "오래된 백업 지움: $(basename "$old")"
        done
    else
        rm -f -- "$DIR/.partial-$name"
        echo "백업 실패 (위 pg_dump 오류 참고)" >&2
        return 1
    fi
}

if [ "${1:-}" = "once" ]; then
    backup_once
    exit
fi

# 이 스크립트가 컨테이너의 PID 1이라 신호 처리기가 없으면 docker stop의 SIGTERM을 무시하고 10초 뒤에야 강제로 꺼진다.
# sleep을 백그라운드로 두고 wait해야 기다리는 중에도 처리기가 바로 돈다
trap 'exit 0' TERM INT
while true; do
    # 실패해도 서비스는 계속 돈다. 오래 실패하면 healthcheck가 unhealthy로 알린다
    backup_once || true
    sleep "$INTERVAL" &
    wait $!
done
