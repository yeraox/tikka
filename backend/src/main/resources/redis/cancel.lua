-- ARGV: reservation id. Releases it whatever its state.
free(ARGV[1], 'released')
return {'OK'}
