-- ARGV: account, limit per minute. Fixed one-minute window. Returns {allowed (1|0), ms until the next window}.
local t = redis.call('TIME')
local now = tonumber(t[1]) * 1000 + math.floor(tonumber(t[2]) / 1000)
local window = math.floor(now / 60000)
local key = 'rate:' .. ARGV[1] .. ':' .. window
local n = redis.call('INCR', key)
if n == 1 then redis.call('PEXPIRE', key, 120000) end
local untilNext = (window + 1) * 60000 - now
if n > tonumber(ARGV[2]) then return {0, untilNext} end
return {1, untilNext}
