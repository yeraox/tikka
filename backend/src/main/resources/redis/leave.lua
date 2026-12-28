-- ARGV: account, event. The buyer leaves the purchase: its session ends, unless a live reservation depends on it.
local acct, event = ARGV[1], ARGV[2]
purgeAccount(acct, nowMs())
if redis.call('HEXISTS', 'acct:' .. acct, event) == 0 then redis.call('DEL', 'co:' .. acct .. ':' .. event) end
return {'OK'}
