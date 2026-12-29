-- ARGV: order id, event, zone, quantity, seat ids ("1,2" or ""). The places sold to the order are free again.
-- The order id makes it safe to repeat.
local orderId, event, zone, qty, seats = ARGV[1], ARGV[2], ARGV[3], tonumber(ARGV[4]), ARGV[5]
if redis.call('SREM', 'soldorders:' .. event, orderId) == 1 then
  if seats ~= '' then
    local freed = {}
    for seat in string.gmatch(seats, '[^,]+') do
      redis.call('SREM', 'sold:' .. event, seat)
      freed[#freed + 1] = tonumber(seat)
    end
    announceSeats(event, zone, 'FREE', freed)
  else
    redis.call('DECRBY', 'soldcnt:' .. event .. ':' .. zone, qty)
    announcePlaces(event, zone)
  end
end
return {'OK'}
