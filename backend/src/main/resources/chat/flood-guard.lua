-- 한 사람이 쓴 글을 세어, 쉬어야 하면 "까닭 끝나는_때"를 돌려준다. 써도 되면 이번 글을 기억하고 아무것도 돌려주지 않는다.
-- Redis는 스크립트를 한 번에 하나씩 끝까지 돌린다. 서버 여러 대가 함께 불러도 읽고 적는 사이에 다른 글이 끼어들지 않는다.
-- KEYS: 쉬는 까닭과 끝나는 때, 최근에 쓴 글의 목록
-- ARGV: 지금, 글 번호, 글의 해시, 빠르기의 개수와 시간, 같은 말의 개수와 시간, 쉬는 시간 (시간은 모두 밀리초)
local now, clientId, text = tonumber(ARGV[1]), ARGV[2], ARGV[3]
local fastLimit, fastWindow = tonumber(ARGV[4]), tonumber(ARGV[5])
local sameLimit, sameWindow = tonumber(ARGV[6]), tonumber(ARGV[7])
local restTime = tonumber(ARGV[8])

local rest = redis.call('GET', KEYS[1])
if rest and tonumber(string.match(rest, '%d+$')) > now then
  return rest
end

local old, fast, same, again = 0, 0, 0, false
for _, said in ipairs(redis.call('LRANGE', KEYS[2], 0, -1)) do
  local at, id, hash, resent = string.match(said, '^(%S+) (%S+) (%S+) (%S+)$')
  at = tonumber(at)
  if at <= now - sameWindow then
    old = old + 1
  else
    if at > now - fastWindow then fast = fast + 1 end
    if id == clientId and hash == text then again = true end
    if hash == text and resent == '0' then same = same + 1 end
  end
end
redis.call('LTRIM', KEYS[2], old, -1)

-- 둘 다 걸리면 되풀이를 알린다. 쉬고 나서도 같은 말은 못 쓰기 때문이다.
-- 답을 못 받아 같은 번호로 다시 보낸 글은 되풀이한 말이 아니다. 번호만 같고 글이 다르면 다시 보낸 것이 아니다. 빠르기에는 넣는다.
local reason
if not again and same >= sameLimit then
  reason = 'CHAT_REPEATED'
elseif fast >= fastLimit then
  reason = 'CHAT_TOO_FAST'
end
if reason then
  rest = string.format('%s %.0f', reason, now + restTime)
  redis.call('SET', KEYS[1], rest, 'PX', restTime)
  return rest
end

redis.call('RPUSH', KEYS[2], table.concat({ ARGV[1], clientId, text, again and '1' or '0' }, ' '))
redis.call('PEXPIRE', KEYS[2], sameWindow)
return nil
