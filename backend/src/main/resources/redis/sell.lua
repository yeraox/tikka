-- ARGV: reservation id, order id, event, zone, quantity, seat ids ("1,2" or "").
-- Turns the places into sold ones. The order id makes it safe to repeat.
local rid, orderId, event, zone, qty, seats = ARGV[1], ARGV[2], ARGV[3], ARGV[4], tonumber(ARGV[5]), ARGV[6]
free(rid, 'quiet')
if redis.call('SADD', 'soldorders:' .. event, orderId) == 1 then
  if seats ~= '' then
    local sold = {}
    for seat in string.gmatch(seats, '[^,]+') do
      redis.call('SADD', 'sold:' .. event, seat)
      sold[#sold + 1] = tonumber(seat)
    end
    announceSeats(event, zone, 'SOLD', sold)
  else
    redis.call('INCRBY', 'soldcnt:' .. event .. ':' .. zone, qty)
    announcePlaces(event, zone)
  end
end
return {'OK'}
