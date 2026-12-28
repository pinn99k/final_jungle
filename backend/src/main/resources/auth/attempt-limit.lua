-- 해 봐도 되면 한 번을 세고 아무것도 돌려주지 않는다. 다 썼으면 세지 않고 풀릴 때까지 남은 밀리초를 돌려준다.
-- 먼저 세고 해 보게 한다. 해 본 뒤에 세면 한꺼번에 보낸 요청이 모두 세기 전에 지나간다.
-- KEYS: 해 본 번호와 그때의 목록
-- ARGV: 할 수 있는 횟수, 기억하는 시간(밀리초), 할 때마다 시간을 처음부터 다시 재면 1, 이번에 해 보는 번호
if redis.call('ZCARD', KEYS[1]) >= tonumber(ARGV[1]) then
  return redis.call('PTTL', KEYS[1])
end
local time = redis.call('TIME')
local now = string.format('%.0f', time[1] * 1000 + math.floor(time[2] / 1000))
redis.call('ZADD', KEYS[1], now, ARGV[4])
if redis.call('ZCARD', KEYS[1]) == 1 or ARGV[3] == '1' then
  redis.call('PEXPIRE', KEYS[1], ARGV[2])
end
return nil
