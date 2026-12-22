-- ARGV: reservation id, minimum ms. Back to a normal reservation, with the time it had left or the minimum.
local rid = ARGV[1]
local r = load(rid)
if not r then return {'NOT_FOUND'} end
if r.state ~= 'PAYING' then return {'OK'} end
local exp = nowMs() + math.max(tonumber(r.rem) or 0, tonumber(ARGV[2]))
redis.call('HSET', 'res:' .. rid, 'state', 'HELD', 'exp', tostring(exp))
redis.call('HDEL', 'res:' .. rid, 'rem')
redis.call('ZADD', 'zexp:' .. r.event .. ':' .. r.zone, exp, rid)
redis.call('ZADD', 'exp:all', exp, rid)
redis.call('ZREM', 'paying', rid)
return {'OK'}
