-- ARGV: account, event, duration ms.
-- Opens the account's purchase session for the event, or answers the live one: the clock never restarts.
local acct, event, duration = ARGV[1], ARGV[2], tonumber(ARGV[3])
local now = nowMs()
local key = 'co:' .. acct .. ':' .. event
local exp = tonumber(redis.call('HGET', key, 'exp') or '0')
if exp > now then return {'OK', tostring(exp), redis.call('HGET', key, 'ext')} end
exp = now + duration
redis.call('HSET', key, 'exp', tostring(exp), 'ext', '0')
redis.call('PEXPIREAT', key, exp + 60000)
return {'OK', tostring(exp), '0'}
