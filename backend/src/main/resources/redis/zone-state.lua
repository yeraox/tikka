-- ARGV: event, zone. Held and sold seats of the event, and the places held and sold in a general zone.
local event, zone = ARGV[1], ARGV[2]
purgeZone(event, zone, nowMs())
return {
  redis.call('HKEYS', 'held:' .. event),
  redis.call('SMEMBERS', 'sold:' .. event),
  redis.call('GET', 'zcnt:' .. event .. ':' .. zone) or '0',
  redis.call('GET', 'soldcnt:' .. event .. ':' .. zone) or '0'
}
