#!/bin/bash
# Leaves the sale as new: no orders, no tickets, nothing reserved. Accounts and events stay.
set -euo pipefail
cd "$(dirname "$0")"
docker compose exec -T postgres psql -U tikka -d tikka -v ON_ERROR_STOP=1 -q \
  -c "TRUNCATE webhook_event, ticket, order_seat, orders CASCADE"
docker compose exec -T redis redis-cli FLUSHALL > /dev/null
