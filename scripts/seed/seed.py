#!/usr/bin/env python3
"""더미 상품을 상품 등록 화면과 같은 길(API)로 올린다. 상품마다 적힌 기업으로 로그인해 그 기업의 상품이 된다.
기업 계정은 companies.sql로 먼저 만들어 둔다. 내 컴퓨터의 앱에만 올린다. 배포 서버에는 --deployed를 붙였을 때만 올린다.

    python -I seed.py --dry-run               # 올리지 않고 기업과 종류가 서버에 있는지, 몇 개를 올릴지 본다
    python -I seed.py                         # products.json을 올린다
    python -I seed.py 새묶음/products.json    # 다른 묶음을 올린다. 사진은 그 파일 옆의 photos/에서 읽는다

비밀번호는 환경변수 TEST_ACCOUNT_PASSWORD에서 읽고, 없으면 물어본다. 화면이나 파일에 적지 않는다.
배포 서버에서는 포근상점만 그 비밀번호를 쓰고, 나머지 기업은 SEED_COMPANY_PASSWORD를 쓴다.
상품마다 요청 번호(Idempotency-Key)가 정해져 있어 몇 번을 돌려도 두 벌이 되지 않는다. 지울 때도 이 번호로 고른다(remove.sql).
"""
import argparse
import atexit
import collections
import csv
import getpass
import http.client
import http.cookies
import json
import os
import pathlib
import re
import sys
import urllib.parse
import uuid

HERE = pathlib.Path(__file__).resolve().parent
LOCAL = {"localhost", "127.0.0.1"}
SHOP = "포근상점"  # 백엔드가 만드는 시험 계정. 나머지 기업은 companies.sql이 만든다
DUMMY_ID = re.compile(r"5eed[0-9a-f]{4}-0000-4000-8000-[0-9a-f]{12}")


class Refused(Exception):
    """서버가 받지 않았다."""


class Changed(Refused):
    """같은 요청 번호로 이미 올라가 있는데 내용이 다르다. 그사이 팔려 재고가 준 상품도 여기에 든다."""


class Api:
    """로그인한 기업 하나. 쿠키는 Secure라서 http인 로컬에서도 보내려고 직접 들고 다닌다."""

    def __init__(self, base):
        self.where = urllib.parse.urlsplit(base)
        self.cookies = {}

    def login(self, email, password):
        self.send("GET", "/api/broadcasts")  # XSRF-TOKEN 쿠키를 받는다
        form = urllib.parse.urlencode({"email": email, "password": password}).encode()
        self.send("POST", "/api/auth/login", form, {"Content-Type": "application/x-www-form-urlencoded"})

        # 중간에 멈추거나 끊어도 로그인이 서버에 남지 않게 끝날 때 나온다.
        atexit.register(self.logout)

    def logout(self):
        try:
            self.send("POST", "/api/auth/logout")
        except Refused as error:
            print(f"로그아웃하지 못했어요. {error}", file=sys.stderr)

    def add(self, number, product, photos):
        mark = uuid.uuid4().hex
        parts = [
            f'--{mark}\r\nContent-Disposition: form-data; name="product"\r\n'
            "Content-Type: application/json\r\n\r\n".encode() + json.dumps(product, ensure_ascii=False).encode()
        ]
        for photo in photos:
            parts.append(
                f'--{mark}\r\nContent-Disposition: form-data; name="images"; filename="product.jpg"\r\n'
                "Content-Type: image/jpeg\r\n\r\n".encode() + photo
            )
        body = b"\r\n".join(parts) + f"\r\n--{mark}--\r\n".encode()
        headers = {"Content-Type": f"multipart/form-data; boundary={mark}", "Idempotency-Key": number}
        return self.send("POST", "/api/products", body, headers)

    def send(self, method, path, body=None, more=None):
        headers = {"Accept": "application/json", **(more or {})}
        if self.cookies:
            headers["Cookie"] = "; ".join(f"{name}={value}" for name, value in self.cookies.items())
        if "XSRF-TOKEN" in self.cookies:
            headers["X-XSRF-TOKEN"] = self.cookies["XSRF-TOKEN"]
        if self.where.scheme == "https":
            connection = http.client.HTTPSConnection(self.where.hostname, self.where.port, timeout=60)
        else:
            connection = http.client.HTTPConnection(self.where.hostname, self.where.port, timeout=60)
        try:
            connection.request(method, path, body, headers)
            response = connection.getresponse()
            answer = response.read()
        except (OSError, http.client.HTTPException) as error:
            raise Refused(f"{self.where.netloc}에 닿지 않아요. ({error!r})") from error
        finally:
            connection.close()
        for line in response.headers.get_all("Set-Cookie") or []:
            for name, morsel in http.cookies.SimpleCookie(line).items():
                if morsel["max-age"] == "0" or not morsel.value:
                    self.cookies.pop(name, None)
                else:
                    self.cookies[name] = morsel.value
        if response.status >= 300:
            kind = Changed if response.status == 409 else Refused
            raise kind(f"{method} {path} 응답 {response.status} {answer.decode('utf-8', 'replace')[:300]}")
        return json.loads(answer).get("data") if answer else None


def read(products):
    """상품 묶음, 기업의 이메일, 사진 폴더. 올리기 전에 알 수 있는 잘못이 있으면 여기서 멈춘다."""
    items = json.loads(products.read_text(encoding="utf-8"))
    photos = products.resolve().parent / "photos"
    with open(HERE / "companies.csv", encoding="utf-8", newline="") as file:
        emails = {row["이름"]: row["이메일"] for row in csv.DictReader(file)}
    wrong = [f"사진이 없어요: {name}" for item in items for name in item["photos"] if not (photos / name).is_file()]
    wrong += [f"명단에 없는 기업이에요: {name}" for name in {item["company"] for item in items} - set(emails)]
    # 이 모양이 아니면 remove.sql이 더미로 알아보지 못해 지우지 않는다.
    wrong += [f"요청 번호가 5eed□□□□-0000-4000-8000-□□□□□□□□□□□□ 모양이 아니에요: {item['id']}" for item in items if not DUMMY_ID.fullmatch(item["id"])]
    wrong += [f"요청 번호가 겹쳐요: {number}" for number, many in collections.Counter(item["id"] for item in items).items() if many > 1]
    if wrong:
        sys.exit("멈춤\n" + "\n".join(wrong[:10]))
    return items, emails, photos


def read_passwords(deployed):
    """포근상점의 비밀번호와 나머지 기업의 비밀번호. 내 컴퓨터에서는 둘이 같다."""
    shop = os.environ.get("TEST_ACCOUNT_PASSWORD") or getpass.getpass("시험 계정 비밀번호: ")
    if not deployed:
        return shop, shop
    return shop, os.environ.get("SEED_COMPANY_PASSWORD") or getpass.getpass("새로 만든 기업의 비밀번호: ")


def check_address(where, deployed):
    if deployed:
        if where.scheme != "https" or not where.hostname:
            sys.exit("멈춤: 배포 서버는 --base에 https로 시작하는 주소를 적어 주세요.")
    elif where.scheme != "http" or where.hostname not in LOCAL:
        sys.exit("멈춤: 이 묶음은 내 컴퓨터의 앱에만 올려요. 배포 서버에 올리기로 정했으면 --deployed를 붙여 주세요.")


def upload(items, shops, kinds, photos):
    """올린 상품의 번호, 이미 있지만 내용이 다른 상품, 올리지 못한 상품. 다섯 개를 못 올리면 멈춘다."""
    added, changed, wrong = [], [], []
    for item in reversed(items):  # 첫 화면은 나중에 올린 것부터 보이므로 뒤에서부터 올린다.
        product = {
            "name": item["name"],
            "price": item["price"],
            "kindId": kinds[item["domain"], item["kind"]],
            "tags": item["tags"],
            "options": item["options"],
            "description": item["description"],
            "details": item["details"],
        }
        try:
            files = [(photos / name).read_bytes() for name in item["photos"]]
            added.append(shops[item["company"]].add(item["id"], product, files)["id"])
        except Changed:
            changed.append(item["name"])
        except Refused as error:
            wrong.append(f"{item['name']}: {error}")
            if len(wrong) == 5:
                break
    return added, changed, wrong


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    sys.stderr.reconfigure(encoding="utf-8")
    parser = argparse.ArgumentParser(description="더미 상품을 올린다")
    parser.add_argument("products", nargs="?", type=pathlib.Path, default=HERE / "products.json", help="상품 묶음")
    parser.add_argument("--base", default="http://localhost:8080", help="백엔드 주소")
    parser.add_argument("--deployed", action="store_true", help="배포 서버에 올린다. --base에 https 주소를 적는다")
    parser.add_argument("--dry-run", action="store_true", help="올리지 않고 서버와 맞는지만 본다")
    options = parser.parse_args()
    where = urllib.parse.urlsplit(options.base)
    check_address(where, options.deployed)

    items, emails, photos = read(options.products)
    shop_password, others_password = read_passwords(options.deployed)
    shops = {}
    try:
        for name in dict.fromkeys(item["company"] for item in items):
            shops[name] = Api(options.base)
            try:
                shops[name].login(emails[name], shop_password if name == SHOP else others_password)
            except Refused as error:
                sys.exit(f"멈춤: {name}(으)로 로그인하지 못했어요. companies.sql을 먼저 돌렸는지, 비밀번호가 맞는지 봐 주세요. {error}")
        some = next(iter(shops.values()))
        # 이름이 같은 종류가 다른 분야에도 있어 분야와 이름을 함께 본다.
        kinds = {(kind["domain"], kind["name"]): kind["id"] for kind in some.send("GET", "/api/products/choices")["kinds"]}
        unknown = {(item["domain"], item["kind"]) for item in items} - set(kinds)
        if unknown:
            sys.exit(f"멈춤: 서버에 없는 종류예요. {sorted(unknown)}")
        if options.dry_run:
            for name, many in collections.Counter(item["company"] for item in items).most_common():
                print(f"{name} {many}")
            print(f"기업 {len(shops)}곳, 상품 {len(items)}개. 올린 것은 없어요.")
            return
        before = {product["id"] for shop in shops.values() for product in shop.send("GET", "/api/products/mine")}
    except Refused as error:
        sys.exit(f"멈춤: {error}")

    added, changed, wrong = upload(items, shops, kinds, photos)
    new = set(added) - before
    print(f"새로 올린 상품 {len(new)}개, 이미 있던 상품 {len(added) - len(new)}개, 올리지 못한 상품 {len(wrong)}개")
    if new:
        print(f"번호 {min(new)}~{max(new)}")
    if changed:
        print(f"이미 있지만 내용이나 재고가 달라 그대로 둔 상품 {len(changed)}개: {', '.join(changed[:5])}")
    if wrong:
        sys.exit("\n".join(wrong))


if __name__ == "__main__":
    main()
