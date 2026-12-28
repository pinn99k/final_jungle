-- 이번에 해 본 것만 목록에서 뺀다. 그사이 시간이 지나 새로 세기 시작했으면 이 번호가 없으므로 아무것도 하지 않는다.
-- 뺀 것 때문에 늘어난 시간이 남지 않게, 남은 것으로 지워질 때를 다시 정한다. 남은 것이 없으면 Redis가 목록을 지운다.
-- KEYS: 해 본 번호와 그때의 목록
-- ARGV: 기억하는 시간(밀리초), 할 때마다 시간을 처음부터 다시 재면 1, 되돌릴 번호
if redis.call('ZREM', KEYS[1], ARGV[3]) == 0 then
  return nil
end
local from = ARGV[2] == '1' and -1 or 0
local at = redis.call('ZRANGE', KEYS[1], from, from, 'WITHSCORES')[2]
if at then
  redis.call('PEXPIREAT', KEYS[1], string.format('%.0f', at + ARGV[1]))
end
return nil
