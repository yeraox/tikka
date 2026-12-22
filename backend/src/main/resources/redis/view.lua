-- ARGV: reservation id, account
local rid, acct = ARGV[1], ARGV[2]
local now = nowMs()
local r = load(rid)
if not r or r.acct ~= acct then return {'NOT_FOUND'} end
if not live(r, now) then free(rid, 'expired') return {'NOT_FOUND'} end
return describe(rid, r)
