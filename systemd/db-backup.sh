#!/usr/bin/env bash
#
# Dumps the live Nibras database (db_nibras2) to ~/mdd/dbk, with GFS rotation (as the old root
# dbbackup.sh did):
#   ~/mdd/dbk/db_nibras2/daily/db_nibras2-YYYY-MM-DD.sql.gz      newest 5 days
#                        weekly/db_nibras2-YYYY-Www.sql.gz       newest 3 ISO weeks
#                        monthly/db_nibras2-YYYY-MM.sql.gz       newest 3 months
#                        yearly/db_nibras2-YYYY.sql.gz           newest 3 years
# One daily file per day (a second run the same day replaces it with the newer dump). The first
# daily of a week/month/year is hardlinked into that tier, so the tiers cost no space until the
# daily copy is pruned.
# Run daily by the systemd --user timer db-backup.timer (Persistent, so a day the laptop was off is
# caught up at the next boot; with linger on it runs without anyone logged in).
#
# The login comes from the server's own ~/.config/nibras2/db.env (SPRING_DATASOURCE_USERNAME /
# _PASSWORD), written into a 600-mode defaults file for the run, so the password is never on a
# command line (ps) or in this script, and a password change doesn't break the backup.
#
# Env overrides: NIBRAS_DB (db_nibras2), NIBRAS_DB_BACKUPS (~/mdd/dbk), NIBRAS_DB_ENV,
#   KEEP_DAILY (5), KEEP_WEEKLY (3), KEEP_MONTHLY (3), KEEP_YEARLY (3).
set -euo pipefail

DB="${NIBRAS_DB:-db_nibras2}"
OUT="${NIBRAS_DB_BACKUPS:-$HOME/mdd/dbk}"
ENV_FILE="${NIBRAS_DB_ENV:-$HOME/.config/nibras2/db.env}"
KEEP_DAILY="${KEEP_DAILY:-5}"
KEEP_WEEKLY="${KEEP_WEEKLY:-3}"
KEEP_MONTHLY="${KEEP_MONTHLY:-3}"
KEEP_YEARLY="${KEEP_YEARLY:-3}"

[ -r "$ENV_FILE" ] || { echo "db-backup: cannot read $ENV_FILE" >&2; exit 1; }
user="$(sed -n 's/^SPRING_DATASOURCE_USERNAME=//p' "$ENV_FILE" | tail -1)"
pass="$(sed -n 's/^SPRING_DATASOURCE_PASSWORD=//p' "$ENV_FILE" | tail -1)"
user="${user:-user1}"
[ -n "$pass" ] || { echo "db-backup: no SPRING_DATASOURCE_PASSWORD in $ENV_FILE" >&2; exit 1; }

BASE="$OUT/$DB"
mkdir -p "$BASE"/{daily,weekly,monthly,yearly}
umask 077
cnf="$(mktemp)"
part=""
trap 'rm -f "$cnf" ${part:+"$part"}' EXIT
printf '[client]\nuser=%s\npassword=%s\ndefault-character-set=utf8mb4\n' "$user" "$pass" > "$cnf"

# hardlink (fallback copy) a daily file into a tier, once per period: the first one wins
promote() {
    local src="$1" dir="$2" name="$3"
    [ -e "$dir/$name" ] && return 0
    ln -f "$src" "$dir/$name" 2>/dev/null || cp -f "$src" "$dir/$name"
    echo "db-backup:   promote -> $(basename "$dir")/$name"
}
# keep only the newest $2 *.sql.gz in dir $1 (the names sort chronologically)
prune() {
    local dir="$1" keep="$2" f
    ls -1 "$dir"/*.sql.gz 2>/dev/null | sort | head -n "-$keep" | while IFS= read -r f; do
        [ -n "$f" ] && rm -f -- "$f" && echo "db-backup:   prune $(basename "$dir")/$(basename "$f")"
    done
}
# daily file $1 for day $2 (YYYY-MM-DD) into the weekly/monthly/yearly tiers
promote_all() {
    promote "$1" "$BASE/weekly"  "$DB-$(date -d "$2" +%G-W%V).sql.gz"
    promote "$1" "$BASE/monthly" "$DB-$(date -d "$2" +%Y-%m).sql.gz"
    promote "$1" "$BASE/yearly"  "$DB-$(date -d "$2" +%Y).sql.gz"
}

# One-time move of the earlier flat dumps ($OUT/$DB-YYYY-MM-DD-HHMM.sql.gz) into the layout,
# oldest first, so each period's first day is the one promoted.
for f in $(ls -1 "$OUT"/"$DB"-*-*-*-*.sql.gz 2>/dev/null | sort); do
    d="$(basename "$f" | sed -E "s/^$DB-([0-9]{4}-[0-9]{2}-[0-9]{2})-[0-9]{4}\.sql\.gz$/\1/")"
    [ "$d" = "$(basename "$f")" ] && continue
    mv -f -- "$f" "$BASE/daily/$DB-$d.sql.gz"
    echo "db-backup: moved $(basename "$f") -> daily/$DB-$d.sql.gz"
    promote_all "$BASE/daily/$DB-$d.sql.gz" "$d"
done

# Room for it? The last dump's size plus a margin, else stop before filling the disk.
last="$(ls -1t "$BASE"/daily/"$DB"-*.sql.gz 2>/dev/null | head -1 || true)"
need=$(( ${last:+$(stat -c %s "$last")}+0 + 200*1024*1024 ))
free=$(( $(df --output=avail -B1 "$OUT" | tail -1) ))
if [ "$free" -lt "$need" ]; then
    echo "db-backup: only $((free/1024/1024)) MB free in $OUT, need ~$((need/1024/1024)) MB — not dumped" >&2
    exit 1
fi

day="$(date +%F)"
file="$BASE/daily/$DB-$day.sql.gz"
part="$BASE/daily/.$DB-$day.part.$$"
# --single-transaction: a consistent InnoDB snapshot without locking the running app out.
mysqldump --defaults-extra-file="$cnf" --single-transaction --quick --routines --triggers \
    --events --hex-blob --default-character-set=utf8mb4 "$DB" | gzip -6 > "$part"
# pipefail catches a failed mysqldump; also refuse a dump with no closing marker.
zcat "$part" | tail -c 200 | grep -q "Dump completed" || { echo "db-backup: dump incomplete" >&2; exit 1; }
# A new inode (rename), so a tier already linked to this morning's dump keeps that one.
mv -f "$part" "$file"
part=""
echo "db-backup: $file ($(du -h "$file" | cut -f1))"
promote_all "$file" "$day"

prune "$BASE/daily"   "$KEEP_DAILY"
prune "$BASE/weekly"  "$KEEP_WEEKLY"
prune "$BASE/monthly" "$KEEP_MONTHLY"
prune "$BASE/yearly"  "$KEEP_YEARLY"
