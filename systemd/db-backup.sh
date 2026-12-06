#!/usr/bin/env bash
#
# Dumps the live Nibras database (db_nibras2) to ~/mdd/db-backups as
#   db_nibras2-YYYY-MM-DD-HHMM.sql.gz
# Run daily by the systemd --user timer db-backup.timer (Persistent, so a day the laptop was off is
# caught up at the next boot; with linger on it runs without anyone logged in).
#
# The login comes from the server's own ~/.config/nibras2/db.env (SPRING_DATASOURCE_USERNAME /
# _PASSWORD), written into a 600-mode defaults file for the run, so the password is never on a
# command line (ps) or in this script.
#
# Env overrides: NIBRAS_DB (db_nibras2), NIBRAS_DB_BACKUPS (~/mdd/db-backups),
#   NIBRAS_DB_KEEP — when set to N, dumps beyond the newest N are removed, except the first one of
#   each month (kept for a year). Unset (the default) removes nothing.
set -euo pipefail

DB="${NIBRAS_DB:-db_nibras2}"
OUT="${NIBRAS_DB_BACKUPS:-$HOME/mdd/db-backups}"
ENV_FILE="${NIBRAS_DB_ENV:-$HOME/.config/nibras2/db.env}"
KEEP="${NIBRAS_DB_KEEP:-}"

[ -r "$ENV_FILE" ] || { echo "db-backup: cannot read $ENV_FILE" >&2; exit 1; }
user="$(sed -n 's/^SPRING_DATASOURCE_USERNAME=//p' "$ENV_FILE" | tail -1)"
pass="$(sed -n 's/^SPRING_DATASOURCE_PASSWORD=//p' "$ENV_FILE" | tail -1)"
user="${user:-user1}"
[ -n "$pass" ] || { echo "db-backup: no SPRING_DATASOURCE_PASSWORD in $ENV_FILE" >&2; exit 1; }

mkdir -p "$OUT"
umask 077
cnf="$(mktemp)"
part=""
trap 'rm -f "$cnf" ${part:+"$part"}' EXIT
printf '[client]\nuser=%s\npassword=%s\ndefault-character-set=utf8mb4\n' "$user" "$pass" > "$cnf"

# Room for it? The last dump's size plus a margin, else stop before filling the disk.
last="$(ls -1t "$OUT"/"$DB"-*.sql.gz 2>/dev/null | head -1 || true)"
need=$(( ${last:+$(stat -c %s "$last")}+0 + 200*1024*1024 ))
free=$(( $(df --output=avail -B1 "$OUT" | tail -1) ))
if [ "$free" -lt "$need" ]; then
    echo "db-backup: only $((free/1024/1024)) MB free in $OUT, need ~$((need/1024/1024)) MB — not dumped" >&2
    exit 1
fi

file="$OUT/$DB-$(date +%Y-%m-%d-%H%M).sql.gz"
part="$file.part"
# --single-transaction: a consistent InnoDB snapshot without locking the running app out.
mysqldump --defaults-extra-file="$cnf" --single-transaction --quick --routines --triggers \
    --events --hex-blob --default-character-set=utf8mb4 "$DB" | gzip -6 > "$part"
# pipefail catches a failed mysqldump; also refuse a dump with no closing marker.
zcat "$part" | tail -c 200 | grep -q "Dump completed" || { echo "db-backup: dump incomplete" >&2; exit 1; }
mv "$part" "$file"
part=""
echo "db-backup: $file ($(du -h "$file" | cut -f1))"

if [ -n "$KEEP" ]; then
    declare -A month_first=()
    # oldest first, so the first seen per month is that month's first dump
    while read -r f; do
        m="$(basename "$f" | sed -E "s/^$DB-([0-9]{4}-[0-9]{2}).*/\1/")"
        [ -z "${month_first[$m]:-}" ] && month_first[$m]="$f"
    done < <(ls -1 "$OUT"/"$DB"-*.sql.gz | sort)
    year_ago="$(date -d '1 year ago' +%Y-%m)"
    ls -1 "$OUT"/"$DB"-*.sql.gz | sort -r | tail -n +"$((KEEP + 1))" | while read -r f; do
        m="$(basename "$f" | sed -E "s/^$DB-([0-9]{4}-[0-9]{2}).*/\1/")"
        if [ "${month_first[$m]:-}" = "$f" ] && [[ "$m" > "$year_ago" ]]; then continue; fi
        rm -f -- "$f" && echo "db-backup: removed old $f"
    done
fi
