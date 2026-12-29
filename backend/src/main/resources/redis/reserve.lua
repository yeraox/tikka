-- ARGV: reservation id, account, event, zone, 'SEATED'|'GENERAL', quantity, event limit, already bought,
--       capacity (general zones), duration ms (unused: the purchase session decides), then the seat ids.
-- Needs a live purchase session ('co:' key, see checkout.lua): the reservation ends when the session ends.
local rid, acct, event, zone, kind = ARGV[1], ARGV[2], ARGV[3], ARGV[4], ARGV[5]
local qty, limit, bought = tonumber(ARGV[6]), tonumber(ARGV[7]), tonumber(ARGV[8])
local capacity, duration = tonumber(ARGV[9]), tonumber(ARGV[10])
local seats = {}
for i = 11, #ARGV do seats[#seats + 1] = ARGV[i] end

local now = nowMs()
purgeAccount(acct, now)
purgeZone(event, zone, now)

-- One purchase per account and event. A reservation being paid is told below as the live one it is.
local live = redis.call('HEXISTS', 'acct:' .. acct, event) == 1
if bought > 0 and not live then return {'ALREADY_PURCHASED_IN_EVENT'} end

local session = 'co:' .. acct .. ':' .. event
local sessionExp = tonumber(redis.call('HGET', session, 'exp') or '0')
if sessionExp <= now then return {'CHECKOUT_EXPIRED'} end
local sessionExt = redis.call('HGET', session, 'ext') or '0'

if live then return {'ALREADY_RESERVED_IN_EVENT'} end
if redis.call('HLEN', 'acct:' .. acct) >= 1 then return {'TOO_MANY_ACTIVE_RESERVATIONS'} end
if qty > limit then return {'PURCHASE_LIMIT_EXCEEDED'} end

if kind == 'SEATED' then
  local unavailable = {}
  for _, seat in ipairs(seats) do
    if redis.call('HEXISTS', 'held:' .. event, seat) == 1 or redis.call('SISMEMBER', 'sold:' .. event, seat) == 1 then
      unavailable[#unavailable + 1] = seat
    end
  end
  if #unavailable > 0 then return {'SEATS_UNAVAILABLE', unpack(unavailable)} end
  for _, seat in ipairs(seats) do redis.call('HSET', 'held:' .. event, seat, rid) end
else
  local held = tonumber(redis.call('GET', 'zcnt:' .. event .. ':' .. zone) or '0')
  local sold = tonumber(redis.call('GET', 'soldcnt:' .. event .. ':' .. zone) or '0')
  if held + sold + qty > capacity then return {'ZONE_FULL'} end
  redis.call('INCRBY', 'zcnt:' .. event .. ':' .. zone, qty)
end

local exp = sessionExp
redis.call('HSET', 'res:' .. rid, 'acct', acct, 'event', event, 'zone', zone, 'qty', qty,
  'seats', table.concat(seats, ','), 'exp', tostring(exp), 'ext', sessionExt, 'state', 'HELD')
redis.call('ZADD', 'zexp:' .. event .. ':' .. zone, exp, rid)
redis.call('ZADD', 'exp:all', exp, rid)
redis.call('HSET', 'acct:' .. acct, event, rid)
if kind == 'SEATED' then
  local held = {}
  for _, seat in ipairs(seats) do held[#held + 1] = tonumber(seat) end
  announceSeats(event, zone, 'HELD', held)
else
  announcePlaces(event, zone)
end
return {'OK', tostring(exp)}
