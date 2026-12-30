-- 한 사람이 쓴 글을 세어, 쉬어야 하면 경고를 하나 올리고 "까닭 끝나는_때 경고_횟수"를 돌려준다.
-- 경고가 쉬는 시간의 개수보다 많아지면 금지라서 끝나는 때가 없다. 써도 되면 이번 글을 기억하고 아무것도 돌려주지 않는다.
-- Redis는 스크립트를 한 번에 하나씩 끝까지 돌린다. 서버 여러 대가 함께 불러도 읽고 적는 사이에 다른 글이 끼어들지 않는다.
-- KEYS: 쉬는 까닭과 끝나는 때, 최근에 쓴 글의 목록, 이 방송에서 받은 경고
-- ARGV: 지금, 글 번호, 글의 해시, 빠르기의 개수와 시간, 같은 말의 개수, 많이 쓴 글의 개수, 이 둘을 세는 시간,
--       경고를 기억하는 시간, 금지를 기억하는 시간, 그 뒤로는 첫 경고부터 차례로 쉬는 시간 (시간은 모두 밀리초)
local now, clientId, text = tonumber(ARGV[1]), ARGV[2], ARGV[3]
local fastLimit, fastWindow = tonumber(ARGV[4]), tonumber(ARGV[5])
local sameLimit, manyLimit, recentWindow = tonumber(ARGV[6]), tonumber(ARGV[7]), tonumber(ARGV[8])
local keepWarnings, keepBan, BEFORE_RESTS = ARGV[9], ARGV[10], 10

local warnings = tonumber(redis.call('GET', KEYS[3]) or 0)
if warnings > #ARGV - BEFORE_RESTS then
  return 'CHAT_BANNED ' .. warnings
end

local rest = redis.call('GET', KEYS[1])
if rest and tonumber(string.match(rest, '%d+$')) > now then
  return rest .. ' ' .. warnings
end

-- 글의 종류. 값을 바꾸면 배포한 뒤 30초 동안 앞 버전이 적은 글을 세지 못한다.
local NEW, AGAIN, BLOCKED = '0', '1', '2'
local old, fast, same, many, again = 0, 0, 0, 0, false
for _, said in ipairs(redis.call('LRANGE', KEYS[2], 0, -1)) do
  local at, id, hash, kind = string.match(said, '^(%S+) (%S+) (%S+) (%S+)$')
  at = tonumber(at)
  if at <= now - recentWindow then
    old = old + 1
  else
    if at > now - fastWindow then fast = fast + 1 end
    if id == clientId and hash == text then again = true end
    if hash == text and kind == NEW then same = same + 1 end
    -- 막혀서 쉬고 나면 처음부터 센다. 쉬기 전에 쓴 글까지 세면 10초를 쉬고 와도 한 줄 만에 또 막힌다.
    many = kind == BLOCKED and 0 or many + 1
  end
end
redis.call('LTRIM', KEYS[2], old, -1)

-- 둘 다 걸리면 되풀이를 알린다. 쉬고 나서도 같은 말은 못 쓰기 때문이다.
-- 답을 못 받아 같은 번호로 다시 보낸 글은 되풀이한 말이 아니다. 번호만 같고 글이 다르면 다시 보낸 것이 아니다. 빠르기와 많이 쓴 글에는 넣는다.
local reason
if not again and same >= sameLimit then
  reason = 'CHAT_REPEATED'
elseif fast >= fastLimit or many >= manyLimit then
  reason = 'CHAT_TOO_FAST'
end
if reason then
  warnings = redis.call('INCR', KEYS[3])
  local restTime = ARGV[BEFORE_RESTS + warnings]
  redis.call('PEXPIRE', KEYS[3], restTime and keepWarnings or keepBan)
  if not restTime then
    return 'CHAT_BANNED ' .. warnings
  end
  rest = string.format('%s %.0f', reason, now + restTime)
  redis.call('SET', KEYS[1], rest, 'PX', restTime)
  -- 막힌 글도 적어 둔다. 쉬고 나서 그대로 다시 누르면 올라가고, 한 번의 도배에 경고가 겹쳐 쌓이지 않는다.
  redis.call('RPUSH', KEYS[2], table.concat({ ARGV[1], clientId, text, BLOCKED }, ' '))
  redis.call('PEXPIRE', KEYS[2], recentWindow)
  return rest .. ' ' .. warnings
end

redis.call('RPUSH', KEYS[2], table.concat({ ARGV[1], clientId, text, again and AGAIN or NEW }, ' '))
redis.call('PEXPIRE', KEYS[2], recentWindow)
return nil
