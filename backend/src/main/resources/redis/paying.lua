-- ARGV: ms. Reservations that have been paying for longer than that.
return redis.call('ZRANGEBYSCORE', 'paying', '-inf', nowMs() - tonumber(ARGV[1]))
