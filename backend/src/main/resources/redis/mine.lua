-- ARGV: account. The account's live reservations.
local acct = ARGV[1]
purgeAccount(acct, nowMs())
local out = {}
local entries = redis.call('HGETALL', 'acct:' .. acct)
for i = 2, #entries, 2 do
  local r = load(entries[i])
  if r then out[#out + 1] = describe(entries[i], r) end
end
return out
