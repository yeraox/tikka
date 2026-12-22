-- Shared by every reservation script. Key layout (one Redis instance, see docs/fases/fase-5.md):
--   res:{id}            hash   acct, event, zone, qty, seats ("1,2,3" or ""), exp (ms), ext (0/1),
--                              state (HELD | PAYING), rem (ms left when it started paying)
--   paying              zset   reservation id by the moment it started paying
--   sold:{event}        set    sold seat ids;  soldcnt:{event}:{zone} places sold in a general zone
--   soldorders:{event}  set    orders already sold, so selling twice has no effect
--   held:{event}        hash   seat id -> reservation id
--   zcnt:{event}:{zone} string places held in a general zone
--   zexp:{event}:{zone} zset   reservation id by expiry
--   exp:all             zset   reservation id by expiry, for the sweeper
--   acct:{account}      hash   event id -> reservation id
-- A reservation counts only while its expiry is after Redis' own clock, whether or not the sweeper has run.

local function nowMs()
  local t = redis.call('TIME')
  return tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)
end

local function load(rid)
  local flat = redis.call('HGETALL', 'res:' .. rid)
  if #flat == 0 then return nil end
  local r = {}
  for i = 1, #flat, 2 do r[flat[i]] = flat[i + 1] end
  return r
end

-- Changes are announced on Redis pub/sub in the same atomic step that makes them, so a subscriber never
-- sees a change that did not happen, nor misses one that did (docs/fases/fase-7.md):
--   avail:{event}   {kind='seats', zoneId, status='HELD'|'FREE'|'SOLD', seatIds}  or  {kind='places', zoneId, held, sold}
--   user:{account}  {kind='reservation-expired', reservationId, eventId}
local function announceSeats(event, zone, status, seatList)
  if #seatList == 0 then return end
  redis.call('PUBLISH', 'avail:' .. event,
    cjson.encode({kind = 'seats', zoneId = tonumber(zone), status = status, seatIds = seatList}))
end

local function announcePlaces(event, zone)
  redis.call('PUBLISH', 'avail:' .. event, cjson.encode({kind = 'places', zoneId = tonumber(zone),
    held = tonumber(redis.call('GET', 'zcnt:' .. event .. ':' .. zone) or '0'),
    sold = tonumber(redis.call('GET', 'soldcnt:' .. event .. ':' .. zone) or '0')}))
end

-- Releases everything a reservation holds. mode: 'quiet' (the caller announces), 'released' (the places
-- are announced as free) or 'expired' (the same, and the owner is told it expired).
local function free(rid, mode)
  local r = load(rid)
  if not r then return end
  local freed = {}
  if r.seats ~= '' then
    for seat in string.gmatch(r.seats, '[^,]+') do
      if redis.call('HGET', 'held:' .. r.event, seat) == rid then
        redis.call('HDEL', 'held:' .. r.event, seat)
        freed[#freed + 1] = tonumber(seat)
      end
    end
  else
    redis.call('DECRBY', 'zcnt:' .. r.event .. ':' .. r.zone, tonumber(r.qty))
  end
  redis.call('ZREM', 'zexp:' .. r.event .. ':' .. r.zone, rid)
  redis.call('ZREM', 'exp:all', rid)
  redis.call('ZREM', 'paying', rid)
  if redis.call('HGET', 'acct:' .. r.acct, r.event) == rid then
    redis.call('HDEL', 'acct:' .. r.acct, r.event)
  end
  redis.call('DEL', 'res:' .. rid)
  if mode ~= 'quiet' then
    if r.seats ~= '' then announceSeats(r.event, r.zone, 'FREE', freed) else announcePlaces(r.event, r.zone) end
    if mode == 'expired' then
      redis.call('PUBLISH', 'user:' .. r.acct,
        cjson.encode({kind = 'reservation-expired', reservationId = rid, eventId = tonumber(r.event)}))
    end
  end
end

local function purgeZone(event, zone, now)
  for _, rid in ipairs(redis.call('ZRANGEBYSCORE', 'zexp:' .. event .. ':' .. zone, '-inf', now)) do
    free(rid, 'expired')
  end
end

-- A reservation is live while it is being paid (its timer is frozen) or until its expiry.
local function live(r, now)
  return r.state == 'PAYING' or tonumber(r.exp) > now
end

-- Drops the account's reservations that have expired, or that no longer exist.
local function purgeAccount(acct, now)
  local entries = redis.call('HGETALL', 'acct:' .. acct)
  for i = 1, #entries, 2 do
    local event, rid = entries[i], entries[i + 1]
    local r = load(rid)
    if not r then
      redis.call('HDEL', 'acct:' .. acct, event)
    elseif not live(r, now) then
      free(rid, 'expired')
    end
  end
end

local function describe(rid, r)
  return {'OK', rid, r.event, r.zone, r.qty, r.seats, r.exp, r.ext, r.state}
end
