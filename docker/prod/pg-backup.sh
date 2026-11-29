#!/usr/bin/env bash
# =============================================================================
# Faza 6: automatyczny backup PostgreSQL (pg_dump, custom format) + rotacja.
# Uruchamiany przez serwis postgres-backup (docker-compose.prod.yml) w pętli.
# Zmienne pochodzi z .env.prod (env_file): POSTGRES_USER / POSTGRES_PASSWORD /
# POSTGRES_DB, opcjonalnie: BACKUP_DIR, BACKUP_RETENTION_DAYS, BACKUP_INTERVAL_SECONDS.
#
# Jednorazowy backup: docker compose -f docker-compose.prod.yml run --rm postgres-backup
# (z BACKUP_ONCE=1 w środowisku — patrz niżej).
# =============================================================================
set -euo pipefail

PGHOST="${PGHOST:-postgres}"
PGPORT="${PGPORT:-5432}"
PGUSER="${PGUSER:-${POSTGRES_USER:-postgres}}"
PGPASSWORD="${PGPASSWORD:-${POSTGRES_PASSWORD:-}}"
PGDATABASE="${PGDATABASE:-${POSTGRES_DB:-aktywny_obywatel}}"
export PGPASSWORD

BACKUP_DIR="${BACKUP_DIR:-/backups}"
RETENTION_DAYS="${BACKUP_RETENTION_DAYS:-14}"
INTERVAL_SECONDS="${BACKUP_INTERVAL_SECONDS:-86400}"

mkdir -p "$BACKUP_DIR"

log() {
  printf '[pg-backup] %s %s\n' "$(date '+%Y-%m-%dT%H:%M:%S%z')" "$*"
}

# Jednorazowy tryb (np. cron na hoście / ręczne uruchomienie)
BACKUP_ONCE="${BACKUP_ONCE:-0}"

while :; do
  STAMP="$(date +%Y%m%d_%H%M%S)"
  FILE="$BACKUP_DIR/${PGDATABASE}_${STAMP}.dump"

  log "Backup $PGDATABASE (host=$PGHOST user=$PGUSER) -> $FILE"
  if pg_dump -h "$PGHOST" -p "$PGPORT" -U "$PGUSER" -d "$PGDATABASE" -Fc -f "$FILE"; then
    SIZE="$(du -h "$FILE" | cut -f1)"
    log "OK ($SIZE)"
    # Czyszczenie: dump + pliki tymczasowe, starsze niż RETENTION_DAYS
    DELETED="$(find "$BACKUP_DIR" -name "${PGDATABASE}_*.dump" -type f -mtime "+${RETENTION_DAYS}" -delete -print | wc -l)"
    [ "$DELETED" -gt 0 ] && log "Rotacja: usunięto $DELETED plik(i) starsze niż $RETENTION_DAYS dni"
  else
    log "BŁĄD: pg_dump zakończył się niepowodzeniem (plik częściowy usunięty)"
    rm -f "$FILE"
  fi

  [ "$BACKUP_ONCE" = "1" ] && exit 0
  sleep "$INTERVAL_SECONDS"
done
