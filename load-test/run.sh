#!/bin/bash
# The whole load test, start to end (docs/fases/fase-9.md):  ./run.sh smoke|full [crowd|stampede]   (default: full crowd)
# Builds the backend, starts two copies behind Nginx, seeds, runs k6 and checks the invariants in the
# database. Exits with an error if k6's thresholds or any check fail. Leaves the stack running;
# stop it with: docker compose down -v
set -euo pipefail
cd "$(dirname "$0")"
MODE="${1:-full}"
PROFILE="${2:-crowd}"
case "$MODE" in smoke|full) ;; *) echo "usage: $0 smoke|full [crowd|stampede]" >&2; exit 2 ;; esac
mkdir -p results && chmod a+rwx results

psql() { docker compose exec -T postgres psql -U tikka -d tikka -v ON_ERROR_STOP=1 "$@"; }
fail=0
problem() { echo "FAIL: $*"; fail=1; }

echo "== Building the backend"
(cd ../backend && ./mvnw -B -q package -DskipTests)

echo "== Starting the stack"
docker compose up -d --build --wait nginx
psql -q -f - < seed.sql
./reset.sh

if [ "$MODE" = full ]; then
  # A freshly started JVM is cold (JIT, class loading): measured, the first sale is 20-50 times slower than
  # the next ones. A real instance would be warm by the time a sale opens, so warm both up first.
  for pass in 1 2; do
    echo "== Warming the backends up ($pass of 2)"
    docker compose --profile tools run --rm k6 run --quiet -e MODE=warmup -e PROFILE="$PROFILE" /load-test/sale.js > /dev/null 2>&1 || true
    ./reset.sh
  done
fi

echo "== Running k6 ($MODE, $PROFILE)"
k6_rc=0
docker compose --profile tools run --rm k6 run --quiet -e MODE="$MODE" -e PROFILE="$PROFILE" /load-test/sale.js | tee "results/k6-$MODE-$PROFILE.txt" || k6_rc=$?
[ "$k6_rc" -eq 0 ] || problem "k6 thresholds or checks failed (exit code $k6_rc)"

echo "== What the sale ended up with"
psql -q -f - < summary.sql

echo "== Invariants in the database (every query must return nothing)"
found="$(psql -At -f - < check-invariants.sql)"
if [ -n "$found" ]; then
  problem "the invariants found:"; echo "$found"
else
  echo "none violated"
fi
pending="$(psql -At -c "SELECT count(*) FROM orders WHERE status = 'PENDING'")"
[ "$pending" -eq 0 ] || problem "$pending orders are still PENDING"

if [ "$MODE" = full ]; then
  places="$(psql -At -c "SELECT COALESCE(sum(o.quantity), 0) FROM orders o JOIN event e ON e.id = o.event_id
                          WHERE e.name = 'Carga B' AND o.status IN ('PENDING', 'PAID')")"
  [ "$places" -eq 200 ] || problem "the general zone did not fill up: $places of 200 places"
  echo "general zone: $places of 200 places sold"
fi

echo "== Requests per copy (Nginx)"
docker compose logs --no-log-prefix nginx | awk '$1 ~ /:8080$/ {print $1}' | sort | uniq -c | tee results/upstreams-$MODE-$PROFILE.txt
copies="$(awk 'END {print NR}' results/upstreams-$MODE-$PROFILE.txt)"
[ "$copies" -ge 2 ] || problem "only $copies copy of the backend answered"

[ "$fail" -eq 0 ] && echo "== PASSED" || echo "== FAILED"
exit "$fail"
