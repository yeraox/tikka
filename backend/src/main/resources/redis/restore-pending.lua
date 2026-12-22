-- ARGV: reservation id, account, event, zone, quantity, seat ids. Recreates, as a payment in progress,
-- a reservation Redis lost while its order was still pending. Does nothing if it is already there.
local rid, acct, event, zone, qty, seats = ARGV[1], ARGV[2], ARGV[3], ARGV[4], tonumber(ARGV[5]), ARGV[6]
if load(rid) then return {'OK'} end
redis.call('HSET', 'res:' .. rid, 'acct', acct, 'event', event, 'zone', zone, 'qty', qty, 'seats', seats,
  'exp', '', 'ext', '1', 'state', 'PAYING', 'rem', '0')
if seats ~= '' then
  for seat in string.gmatch(seats, '[^,]+') do redis.call('HSETNX', 'held:' .. event, seat, rid) end
else
  redis.call('INCRBY', 'zcnt:' .. event .. ':' .. zone, qty)
end
redis.call('HSETNX', 'acct:' .. acct, event, rid)
redis.call('ZADD', 'paying', nowMs(), rid)
return {'OK'}
