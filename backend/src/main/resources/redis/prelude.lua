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

-- Releases everything a reservation holds.
local function free(rid)
  local r = load(rid)
  if not r then return end
  if r.seats ~= '' then
    for seat in string.gmatch(r.seats, '[^,]+') do
      if redis.call('HGET', 'held:' .. r.event, seat) == rid then
        redis.call('HDEL', 'held:' .. r.event, seat)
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
end

local function purgeZone(event, zone, now)
  for _, rid in ipairs(redis.call('ZRANGEBYSCORE', 'zexp:' .. event .. ':' .. zone, '-inf', now)) do
    free(rid)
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
      free(rid)
    end
  end
end

local function describe(rid, r)
  return {'OK', rid, r.event, r.zone, r.qty, r.seats, r.exp, r.ext, r.state}
end
