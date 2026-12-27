#!/usr/bin/env python3
"""첫 화면을 채우는 상품 100개와 방송 8개를 화면과 같은 길(API)로 올린다.

    python3 -I seed.py                                   # 내 컴퓨터의 앱(http://localhost:8080)
    python3 -I seed.py --live 2                          # 방송 두 개를 켜고 첫 상품까지 소개한다
    python3 -I seed.py --base https://주소 --deployed     # 배포 서버. 상품만 올린다

비밀번호는 환경변수 TEST_ACCOUNT_PASSWORD에서 읽고, 없으면 물어본다. 화면이나 파일에 적지 않는다.
이미 같은 이름의 상품이나 방송이 있으면 건너뛰므로 여러 번 돌려도 두 벌이 되지 않는다.
"""
import argparse
import getpass
import http.cookies
import json
import os
import pathlib
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid

HERE = pathlib.Path(__file__).resolve().parent
LOCAL = {"localhost", "127.0.0.1"}
COMPANY = "company@tcomuse.test"
HOST = "showhost@tcomuse.test"


class NoRedirect(urllib.request.HTTPRedirectHandler):
    """로그인 정보를 다른 주소로 들고 가지 않게 한다."""

    def redirect_request(self, *args):
        return None


class Api:
    """로그인한 사람 하나. 쿠키는 Secure라서 http인 로컬에서도 보내려고 직접 들고 다닌다."""

    def __init__(self, base, email, password):
        self.base = base.rstrip("/")
        self.cookies = {}
        handlers = [NoRedirect]
        if urllib.parse.urlsplit(base).hostname in LOCAL:
            handlers.append(urllib.request.ProxyHandler({}))
        self.opener = urllib.request.build_opener(*handlers)
        self.get("/api/broadcasts")  # XSRF-TOKEN 쿠키를 받는다
        form = urllib.parse.urlencode({"email": email, "password": password}).encode()
        self.send("POST", "/api/auth/login", form, "application/x-www-form-urlencoded")
        self.me = self.get("/api/auth/me")

    def get(self, path):
        return self.send("GET", path)

    def post(self, path, body=None):
        data = None if body is None else json.dumps(body, ensure_ascii=False).encode()
        return self.send("POST", path, data or b"", "application/json")

    def upload(self, path, product, image):
        mark = uuid.uuid4().hex
        head = (
            f'--{mark}\r\nContent-Disposition: form-data; name="product"\r\n'
            "Content-Type: application/json\r\n\r\n"
            + json.dumps(product, ensure_ascii=False)
            + f'\r\n--{mark}\r\nContent-Disposition: form-data; name="image"; filename="product.jpg"\r\n'
            "Content-Type: image/jpeg\r\n\r\n"
        ).encode()
        body = head + image + f"\r\n--{mark}--\r\n".encode()
        return self.send("POST", path, body, f"multipart/form-data; boundary={mark}")

    def send(self, method, path, data=None, content_type=None):
        request = urllib.request.Request(self.base + path, data=data, method=method)
        request.add_header("Accept", "application/json")
        if content_type:
            request.add_header("Content-Type", content_type)
        if self.cookies:
            request.add_header("Cookie", "; ".join(f"{k}={v}" for k, v in self.cookies.items()))
        if "XSRF-TOKEN" in self.cookies:
            request.add_header("X-XSRF-TOKEN", self.cookies["XSRF-TOKEN"])
        try:
            with self.opener.open(request, timeout=30) as response:
                self.keep(response.headers)
                body = response.read()
        except urllib.error.HTTPError as error:
            detail = error.read().decode("utf-8", "replace")[:300]
            sys.exit(f"멈춤: {method} {path} 응답 {error.code} {detail}")
        except urllib.error.URLError as error:
            sys.exit(f"멈춤: {self.base}에 닿지 않아요. ({error.reason})")
        return json.loads(body).get("data") if body else None

    def keep(self, headers):
        for line in headers.get_all("Set-Cookie") or []:
            for name, morsel in http.cookies.SimpleCookie(line).items():
                if morsel["max-age"] == "0" or not morsel.value:
                    self.cookies.pop(name, None)
                else:
                    self.cookies[name] = morsel.value


def read(name):
    return json.loads((HERE / name).read_text(encoding="utf-8"))


def upload_products(company, products, wait):
    choices = company.get("/api/products/choices")
    kinds = {}
    for kind in choices["kinds"]:
        kinds.setdefault(kind["name"], kind["id"])
    unknown = [p["name"] for p in products if p["kind"] and p["kind"] not in kinds]
    unknown += [p["name"] for p in products if p["color"] and p["color"] not in choices["colors"]]
    if unknown:
        sys.exit(f"멈춤: 서버에 없는 종류나 색이 적힌 상품이에요. {unknown}")
    ids = {p["name"]: p["id"] for p in company.get("/api/products/mine")}
    added = 0
    # 첫 화면은 나중에 올린 것부터 보이므로 뒤에서부터 올린다.
    for product in reversed(products):
        if product["name"] in ids:
            continue
        image = (HERE / "photos" / product["photo"]).read_bytes()
        body = {
            key: product[key]
            for key in ("name", "price", "stock", "material", "care", "sizeGuide", "color", "tags")
        }
        body["kindId"] = kinds.get(product["kind"])
        company.upload("/api/products", body, image)
        added += 1
        print(f"  {added:3} {product['name']}")
        time.sleep(wait)
    print(f"상품: {added}개 올림, {len(products) - added}개는 이미 있어서 건너뜀")
    return {p["name"]: p["id"] for p in company.get("/api/products/mine")}


def make_broadcasts(company, host, broadcasts, ids, live):
    titles = {b["title"] for b in company.get("/api/broadcasts/mine")}
    missing = [b for b in broadcasts if b["title"] not in titles]
    for broadcast in missing:
        product_ids = [ids[name] for name in broadcast["products"]]
        body = {"title": broadcast["title"], "hostId": host.me["id"], "productIds": product_ids}
        company.post("/api/broadcasts", body)
    print(f"방송: {len(missing)}개 만듦, {len(broadcasts) - len(missing)}개는 이미 있어서 건너뜀")

    waiting = {b["title"]: b["id"] for b in company.get("/api/broadcasts/mine") if b["status"] == "SCHEDULED"}
    # 첫 화면은 나중에 켠 방송부터 보이므로 뒤에서부터 켠다.
    for broadcast in reversed(broadcasts[:live]):
        if broadcast["title"] in waiting:
            path = f"/api/broadcasts/{waiting[broadcast['title']]}"
            host.post(f"{path}/start")
            host.post(f"{path}/current-product", {"productId": ids[broadcast["products"][0]]})
            print(f"  켬: {broadcast['title']}")


def main():
    parser = argparse.ArgumentParser(description="첫 화면을 채우는 상품과 방송을 올린다")
    parser.add_argument("--base", default="http://localhost:8080")
    parser.add_argument("--live", type=int, default=0, help="앞에서부터 켤 방송 수 (로컬에서만)")
    parser.add_argument("--deployed", action="store_true", help="내 컴퓨터가 아닌 서버에 상품만 올린다")
    options = parser.parse_args()

    where = urllib.parse.urlsplit(options.base)
    local = where.hostname in LOCAL
    if not local:
        if not options.deployed:
            sys.exit("멈춤: 내 컴퓨터가 아닌 주소예요. 올린 상품은 화면에서 지울 수 없어요. 정말 올리려면 --deployed를 붙이세요.")
        if where.scheme != "https":
            sys.exit("멈춤: 배포 서버는 https 주소여야 해요.")
        if options.live:
            sys.exit("멈춤: 배포 서버에서는 방송을 켜지 않아요. 영상이 없는 방송이 되고 2시간 뒤에 끝나요.")

    password = os.environ.get("TEST_ACCOUNT_PASSWORD") or getpass.getpass("시험 계정 비밀번호: ")
    products = read("products.json")
    company = Api(options.base, COMPANY, password)
    ids = upload_products(company, products, wait=0 if local else 0.5)
    if local:
        make_broadcasts(company, Api(options.base, HOST, password), read("broadcasts.json"), ids, options.live)


if __name__ == "__main__":
    main()
