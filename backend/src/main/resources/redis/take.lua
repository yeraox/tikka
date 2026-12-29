-- ARGV: order id, event, zone, 'SEATED'|'GENERAL', quantity, capacity (general zones), seat ids ("1,2" or "").
-- Sells free places to an order that is already paid: it is changing to this function of its event.
local orderId, event, zone, kind = ARGV[1], ARGV[2], ARGV[3], ARGV[4]
local qty, capacity, seats = tonumber(ARGV[5]), tonumber(ARGV[6]), ARGV[7]
purgeZone(event, zone, nowMs())
if redis.call('SISMEMBER', 'soldorders:' .. event, orderId) == 1 then return {'ALREADY_TAKEN'} end

if kind == 'SEATED' then
  local taken, unavailable = {}, {'SEATS_UNAVAILABLE'}
  for seat in string.gmatch(seats, '[^,]+') do
    if redis.call('HEXISTS', 'held:' .. event, seat) == 1 or redis.call('SISMEMBER', 'sold:' .. event, seat) == 1 then
      unavailable[#unavailable + 1] = seat
    end
    taken[#taken + 1] = tonumber(seat)
  end
  if #unavailable > 1 then return unavailable end
  for _, seat in ipairs(taken) do redis.call('SADD', 'sold:' .. event, seat) end
  announceSeats(event, zone, 'SOLD', taken)
else
  local held = tonumber(redis.call('GET', 'zcnt:' .. event .. ':' .. zone) or '0')
  local sold = tonumber(redis.call('GET', 'soldcnt:' .. event .. ':' .. zone) or '0')
  if held + sold + qty > capacity then return {'ZONE_FULL'} end
  redis.call('INCRBY', 'soldcnt:' .. event .. ':' .. zone, qty)
  announcePlaces(event, zone)
end
redis.call('SADD', 'soldorders:' .. event, orderId)
return {'OK'}
