-- ARGV: batch size. Releases the reservations that have expired; returns how many.
local expired = redis.call('ZRANGEBYSCORE', 'exp:all', '-inf', nowMs(), 'LIMIT', 0, tonumber(ARGV[1]))
for _, rid in ipairs(expired) do free(rid, 'expired') end
return #expired
