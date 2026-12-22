-- ARGV: reservation id, account, extension ms
local rid, acct, extension = ARGV[1], ARGV[2], tonumber(ARGV[3])
local now = nowMs()
local r = load(rid)
if not r or r.acct ~= acct then return {'NOT_FOUND'} end
if r.state == 'PAYING' then return {'PAYMENT_IN_PROGRESS'} end
if not live(r, now) then free(rid, 'expired') return {'NOT_FOUND'} end
if r.ext == '1' then return {'EXTENSION_ALREADY_USED'} end
local exp = tonumber(r.exp) + extension
redis.call('HSET', 'res:' .. rid, 'exp', tostring(exp), 'ext', '1')
redis.call('ZADD', 'zexp:' .. r.event .. ':' .. r.zone, exp, rid)
redis.call('ZADD', 'exp:all', exp, rid)
return describe(rid, load(rid))
