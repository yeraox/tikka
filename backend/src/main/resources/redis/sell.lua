-- ARGV: reservation id, order id, event, zone, quantity, seat ids ("1,2" or "").
-- Turns the places into sold ones. The order id makes it safe to repeat.
local rid, orderId, event, zone, qty, seats = ARGV[1], ARGV[2], ARGV[3], ARGV[4], tonumber(ARGV[5]), ARGV[6]
free(rid)
if redis.call('SADD', 'soldorders:' .. event, orderId) == 1 then
  if seats ~= '' then
    for seat in string.gmatch(seats, '[^,]+') do redis.call('SADD', 'sold:' .. event, seat) end
  else
    redis.call('INCRBY', 'soldcnt:' .. event .. ':' .. zone, qty)
  end
end
return {'OK'}
