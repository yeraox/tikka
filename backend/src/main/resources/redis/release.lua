-- ARGV: reservation id, account
local rid, acct = ARGV[1], ARGV[2]
local now = nowMs()
local r = load(rid)
if not r or r.acct ~= acct then return {'NOT_FOUND'} end
if r.state == 'PAYING' then return {'PAYMENT_IN_PROGRESS'} end
local alive = live(r, now)
free(rid, alive and 'released' or 'expired')
if not alive then return {'NOT_FOUND'} end
return {'OK'}
