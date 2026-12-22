-- ARGV: reservation id, account. Starts the payment: the timer stops and the places stay held.
local rid, acct = ARGV[1], ARGV[2]
local now = nowMs()
local r = load(rid)
if not r or r.acct ~= acct then return {'NOT_FOUND'} end
if r.state == 'PAYING' then return {'PAYMENT_IN_PROGRESS'} end
local exp = tonumber(r.exp)
if exp <= now then free(rid, 'expired') return {'NOT_FOUND'} end
redis.call('HSET', 'res:' .. rid, 'state', 'PAYING', 'rem', tostring(exp - now), 'exp', '')
redis.call('ZREM', 'zexp:' .. r.event .. ':' .. r.zone, rid)
redis.call('ZREM', 'exp:all', rid)
redis.call('ZADD', 'paying', now, rid)
return {'OK', rid, r.event, r.zone, r.qty, r.seats, tostring(exp - now), r.ext}
