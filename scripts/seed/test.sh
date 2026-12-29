#!/bin/sh
# companies.sql과 remove.sql이 더미만 만들고 지우는지 본다. 표의 모양만 베낀 새 DB에서 돌리고 끝나면 지운다. 원래 DB는 읽기만 한다.
#
#   cd scripts/seed
#   sh test.sh postgresql://사용자:비밀번호@localhost:5432/tcomuse
set -eu
cd "$(dirname "$0")"
from=${1:?"DB 주소를 적어 주세요. 예: sh test.sh postgresql://사용자:비밀번호@localhost:5432/tcomuse"}
name="seed_test_$$"
to="${from%/*}/$name"
psql "$from" -qc "CREATE DATABASE $name"
trap 'psql "$from" -qc "DROP DATABASE $name"' EXIT
pg_dump --schema-only --no-owner --no-privileges "$from" | psql "$to" -q -v ON_ERROR_STOP=1 -o /dev/null

run() { psql "$to" -q -v ON_ERROR_STOP=1 -o /dev/null "$@"; }
expect() {
  got=$(psql "$to" -Atc "$2")
  if [ "$got" != "$3" ]; then
    echo "틀림: $1. $3이어야 하는데 $got" >&2
    exit 1
  fi
  echo "맞음: $1"
}

# 1~4는 원래 있던 회원. 2는 명단의 이메일로 가입한 손님, 3은 명단의 이메일을 쓰는 다른 기업, 4는 명단에 없는 seed- 기업이다.
run <<'SQL'
INSERT INTO members (id, email, password_hash, nickname, role, created_at) OVERRIDING SYSTEM VALUE VALUES
    (1, 'company@tcomuse.test', '처음', '포근상점', 'COMPANY', now()),
    (2, 'seed-0002@tcomuse.test', '손님', '손님', 'BUYER', now()),
    (3, 'seed-0003@tcomuse.test', '다른 기업', '다른 기업', 'COMPANY', now()),
    (4, 'seed-real@tcomuse.test', '진짜 기업', '진짜 기업', 'COMPANY', now());
ALTER TABLE members ALTER COLUMN id RESTART WITH 100;
SQL
# 주소가 내 컴퓨터가 아닌 것처럼 잇는다.
for file in companies.sql remove.sql; do
  if psql "$to?host=not-my-computer&hostaddr=127.0.0.1" -q -v ON_ERROR_STOP=1 -o /dev/null -f "$file" 2>/dev/null; then
    echo "틀림: 배포 서버라는 표시가 없는데 $file이 멈추지 않았다" >&2
    exit 1
  fi
done
echo "맞음: 표시가 없으면 다른 컴퓨터의 DB에서 멈춤"
while read -r address; do
  # shellcheck disable=SC2086
  if ! python3 -I seed.py $address </dev/null 2>&1 | grep -q "^멈춤: \(이 묶음은\|배포 서버는\)"; then
    echo "틀림: seed.py가 $address에서 멈추지 않았다" >&2
    exit 1
  fi
done <<'END'
--base https://example.invalid
--base http://example.invalid
--deployed
--deployed --base http://example.invalid
END
echo "맞음: 상품은 주소와 표시가 맞을 때만 올림"
for wrong in "" "y0abc"; do
  if run -v deployed=1 -v password_hash="$wrong" -f companies.sql 2>/dev/null; then
    echo "틀림: 배포 서버인데 해시 없이 돌았다" >&2
    exit 1
  fi
done
expect "배포 서버에는 해시 없이 만들지 않음" "SELECT count(*) FROM members" 4
hash='$2y$10$abcdefghijklmnopqrstuuABCDEFGHIJKLMNOPQRSTUVWXYZ01234'
run -v deployed=1 -v password_hash="$hash" -f companies.sql
expect "배포 서버에는 51번까지만, 받은 비밀번호로 만듦" "SELECT count(*) FROM members WHERE id >= 100 AND role = 'COMPANY' AND password_hash = '$hash'" 48
expect "배포 서버의 포근상점과 원래 있던 회원은 그대로" "SELECT string_agg(password_hash, ',' ORDER BY id) FROM members WHERE id < 100" "처음,손님,다른 기업,진짜 기업"
run -f companies.sql
expect "명단에서 새로 만든 기업" "SELECT count(*) FROM members WHERE id >= 100 AND role = 'COMPANY'" 1997
run -c "UPDATE members SET password_hash = '바꿈' WHERE id = 1"
run -f companies.sql
expect "두 번 돌려도 그대로" "SELECT count(*) FROM members" 2001
expect "만든 기업의 비밀번호는 포근상점을 따라감" "SELECT count(*) FROM members WHERE id >= 100 AND password_hash = '바꿈'" 1997
expect "원래 있던 회원의 비밀번호는 그대로" "SELECT string_agg(password_hash, ',' ORDER BY id) FROM members WHERE id IN (2, 3, 4)" "손님,다른 기업,진짜 기업"

# 상품 1~3만 더미다. 3은 방송에 나왔다. 4와 5는 요청 번호의 앞 네 글자만 같은 상품, 6은 명단에 없는 기업의 상품, 7은 요청 번호가 없는 옛 상품, 8은 명단의 이메일을 쓰는 다른 기업의 상품이다.
run <<'SQL'
INSERT INTO products (id, company_id, request_id, name, image_url, price, created_at) OVERRIDING SYSTEM VALUE
SELECT v.id, coalesce(v.company, (SELECT id FROM members WHERE email = 'seed-0010@tcomuse.test')), v.request::uuid, '상품', '/x', 1000, now()
FROM (VALUES
    (1, 1, '5eed0100-0000-4000-8000-000000000001'),
    (2, NULL, '5eed0100-0000-4000-8000-000000000002'),
    (3, 1, '5eed0100-0000-4000-8000-000000000003'),
    (4, 1, '5eed0100-3c1f-4a7e-9b52-7d1e0c9a4f33'),
    (5, NULL, '5eedabcd-0000-4000-9000-000000000001'),
    (6, 4, '5eed0100-0000-4000-8000-000000000001'),
    (7, 1, NULL),
    (8, 3, '5eed0100-0000-4000-8000-000000000001')) AS v (id, company, request);
INSERT INTO product_options (product_id, stock) SELECT id, 1 FROM products;
INSERT INTO members (id, email, password_hash, nickname, role, created_at) OVERRIDING SYSTEM VALUE
VALUES (5, 'host@example.com', '진행자', '진행자', 'SHOWHOST', now());
INSERT INTO broadcasts (id, company_id, host_id, title, status, scheduled_at, created_at) OVERRIDING SYSTEM VALUE
VALUES (1, 1, 5, '방송', 'SCHEDULED', now(), now());
INSERT INTO broadcast_products (broadcast_id, product_id, position) VALUES (1, 3, 1);
SQL
run -f remove.sql -v companies=0
expect "방송에 안 나온 더미 상품만 지움" "SELECT string_agg(id::text, ',' ORDER BY id) FROM products" "3,4,5,6,7,8"
expect "남은 상품의 재고도 그대로" "SELECT count(*) FROM product_options" 6
expect "companies=0이면 기업은 그대로" "SELECT count(*) FROM members" 2002
run -v companies=1 -f remove.sql
expect "companies=1이면 만든 기업만 지우고, 상품이 남은 기업은 남김" "SELECT string_agg(email, ',' ORDER BY id) FROM members" \
  "company@tcomuse.test,seed-0002@tcomuse.test,seed-0003@tcomuse.test,seed-real@tcomuse.test,host@example.com,seed-0010@tcomuse.test"
echo "모두 맞음"
