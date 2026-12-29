#!/usr/bin/env python3
"""더미 상품 묶음이 가이드(.agents/skills/dummy-products/SKILL.md)의 규칙에 맞는지 본다. 아무것도 고치거나 올리지 않는다.

    python -I check.py products.json            # 규칙마다 몇 개가 걸렸는지와 예
    python -I check.py products.json --all      # 걸린 것 모두

사진과 맞는지는 여기서 볼 수 없다. 사진을 크게 열어 보고 확인한다. 꼭 적을 칸이 빠졌는지는 서버가 올릴 때 본다.
"""
import argparse
import collections
import csv
import itertools
import json
import pathlib
import re
import sys

FAKE = re.compile(r"시연용|가짜|실제 아님|실제로 팔|DEMO")
NONE = "해당 없음"
DUMMY_ID = re.compile(r"5eed[0-9a-f]{4}-0000-4000-8000-[0-9a-f]{12}")  # seed.py와 remove.sql이 더미를 알아보는 모양
# "상세페이지 참조"라고 적어도 되는 칸과, 그때 설명에 있어야 하는 말. 손님이 찾거나 안전에 필요한 칸(소재, 크기, 제조국, 원산지, 인증, 알레르기, 사용 연령)은 뺐다
SEE_PAGE_OK = {"care": "관리|세탁|보관", "cautions": "주의|확인", "contents": "구성", "warranty": "보증", "chemicals": "성분|물질", "intake": "먹는|섭취"}
SEE_PAGE = re.compile(r"상세\s?(페이지|설명)\s?참[조고]")
PHONE = re.compile(r"\d{2,4}-\d{3,4}-\d{4}|\b1\d{3}-\d{4}\b")
SAFE_PHONE = re.compile(r"0\d{1,2}-000-\d{4}")  # 국번은 2~9로 시작하므로 000 국번은 실제로 없다
NUMBER_FIELDS = ("certification", "permit", "chemicalNo", "traceNo")
COLORS = "화이트 블랙 레드 블루 네이비 그레이 라이트그레이 베이지 브라운 핑크 민트 옐로우 그린 카키 실버 골드 차콜 카멜 머스터드 오렌지 스카이블루 하늘색 흰색 검은색 빨간색 파란색 회색 갈색 노란색 초록색 은색 금색 퍼플 아이보리 그린그레이".split()
# 한 묶음에서 이 칸들이 한 값에 몰리면 찍어 낸 티가 난다
SPREAD = ("maker", "service", "warranty", "releasedOn", "madeOn")
UNIT = r"mAh|ml|L|kg|g|cm|mm|m|W|dB|V|장|개|매|정|알|색|쪽|칸|겹|단계|시간|인치|인용|인분|구|종"


with open(pathlib.Path(__file__).resolve().parent / "companies.csv", encoding="utf-8", newline="") as file:
    CARDS = {row["이름"]: row for row in csv.DictReader(file)}


def text_of(answer):
    if isinstance(answer, dict):
        return f"{answer.get('value')}{answer.get('unit', '')}"
    return str(answer)


def number(answer, scale):
    """{"value": 1.2, "unit": "kg"} → 1200. 단위가 scale에 없으면 None."""
    if isinstance(answer, dict) and answer.get("unit") in scale:
        return answer["value"] * scale[answer["unit"]]
    return None


GRAM = {"g": 1, "kg": 1000}
LITER = {"ml": 0.001, "L": 1}


def dims(text):
    """'가로 36.5 × 높이 54 × 폭 26cm' → [36.5, 54, 26] (cm). 세 수가 아니면 None."""
    found = re.search(r"(\d[\d.]*)\D{0,8}×\D{0,8}(\d[\d.]*)\D{0,8}×\D{0,8}(\d[\d.]*)\s*(cm|mm)", text or "")
    if not found:
        return None
    size = [float(found[n]) for n in (1, 2, 3)]
    return [n / 10 for n in size] if found[4] == "mm" else size


def tag_problem(tag, item, say, facts):
    """태그마다 근거가 되는 칸. 근거가 없거나 반대면 까닭을 돌려준다."""
    d = item["details"]
    noise = number(d.get("noise"), {"dB": 1})
    grams = number(d.get("weight"), GRAM)
    material = " ".join(text_of(d.get(k, "")) for k in ("material", "filling"))
    if tag == "저소음" and (noise is None or noise > 40):
        return "소음 칸이 없거나 40dB보다 큼"
    if tag == "방수" and d.get("waterproof") == "안 돼요":
        return "방수가 '안 돼요'"
    if tag == "방수" and "waterproof" not in d and "방수" not in facts:
        return "방수라는 근거가 없음"
    if tag == "접이식" and not re.search(r"접", say + facts):
        return "접는다는 말이 어디에도 없음"
    if tag == "가죽" and "가죽" not in material:
        return "소재에 가죽이 없음"
    if tag == "울" and "울" not in material:
        return "소재에 울이 없음"
    if tag == "면" and "면" not in material:
        return "소재에 면이 없음"
    if tag == "얇은" and d.get("thickness") not in (None, "얇아요"):
        return "두께가 '얇아요'가 아님"
    if tag == "두꺼운" and d.get("thickness") not in (None, "두꺼워요"):
        return "두께가 '두꺼워요'가 아님"
    if tag == "여름용" and d.get("season") not in (None, "여름", "사계절"):
        return "계절이 여름이 아님"
    if tag == "겨울용" and (d.get("season") not in (None, "겨울", "사계절") or d.get("thickness") == "얇아요"):
        return "계절이나 두께가 겨울과 안 맞음"
    if tag == "가벼운" and grams is None:
        return "무게 칸이 없음"
    if tag == "대용량" and not re.search(r"\d", item["name"]):
        return "이름에 양이 없음"
    if tag == "강아지용" and d.get("petKind") == "고양이" or tag == "고양이용" and d.get("petKind") == "강아지":
        return "대상 동물이 다름"
    if tag == "무선" and "유선" in facts or tag == "유선" and "블루투스" in facts:
        return "연결 방식이 다름"
    if tag == "캠핑용" and not re.search(r"캠핑|야외|산|차박", say + facts):
        return "캠핑에 쓴다는 말이 없음"
    return None


def look_company(item):
    """상품의 기업 칸이 기업 명단(companies.csv)과 같은지."""
    card = CARDS.get(item.get("company"))
    if card is None:
        yield "명단에 없는 기업", str(item.get("company"))
        return
    d = item["details"]
    if item["domain"] != card["분야"] or item["kind"] not in card["파는 종류"].split("/"):
        yield "그 기업이 팔지 않는 종류", f"{card['이름']}: {item['kind']}"
    country = re.sub(r"\(.*", "", text_of(d.get("country", ""))).strip()
    if country and country not in card["만드는 나라"].split("/"):
        yield "제조국이 명단과 다름", f"{card['이름']}: {country}"
    for phone in PHONE.findall(text_of(d.get("service", ""))):
        if phone != card["A/S 전화"]:
            yield "A/S 전화가 명단과 다름", f"{card['이름']}: {phone}"
    if "warranty" in d and text_of(d["warranty"]) not in (card["품질보증"], "상세페이지 참조"):
        yield "품질보증이 명단과 다름", f"{card['이름']}: {text_of(d['warranty'])[:30]}"
    if card["상세페이지 참조"] != "씀" and any(SEE_PAGE.fullmatch(str(value).strip()) for value in d.values()):
        yield "'상세페이지 참조'를 쓰지 않는 기업", card["이름"]


def look(item):
    """상품 하나에서 틀린 것. (규칙, 까닭)을 하나씩 돌려준다."""
    d = item["details"]
    description = item["description"]
    facts = " ".join(text_of(v) for v in d.values())
    say = item["name"] + " " + description
    options = item["options"]
    colors = {o["color"] for o in options if o["color"]}
    sizes = {o["size"] for o in options if o["size"]}

    yield from look_company(item)
    if not DUMMY_ID.fullmatch(str(item.get("id"))):
        yield "요청 번호의 모양이 다름", str(item.get("id"))
    if FAKE.search(say + facts):
        yield "가짜라는 말이 칸에 있음", FAKE.search(say + facts)[0]
    for phone in PHONE.findall(facts + say):
        if not SAFE_PHONE.fullmatch(phone):
            yield "걸릴 수 있는 전화번호", phone
    for key in NUMBER_FIELDS:
        value = text_of(d.get(key, ""))
        if re.search(r"[1-9]", value):
            yield "진짜로 보이는 인증·신고 번호", f"{key}: {value}"

    for key, value in d.items():
        if isinstance(value, str) and SEE_PAGE.fullmatch(value.strip()):
            if key not in SEE_PAGE_OK:
                yield "'상세페이지 참조'를 쓰면 안 되는 칸", key
            elif not re.search(rf"■ ?[^\n]*({SEE_PAGE_OK[key]})", description):
                yield "'상세페이지 참조'인데 설명에 그 내용이 없음", key

    named = [c for c in COLORS if re.search(rf"(^|\s){c}(\s|$)", item["name"])]
    if named and len(colors) > 1:
        yield "색이 여럿인데 이름에 색 하나", f"{named[0]} / {', '.join(sorted(colors))}"
    seen = item.get("photoColors")
    if len(colors) > 1 and (seen is None or colors - set(seen)):
        yield "사진에 없는 색을 팖", ", ".join(sorted(colors - set(seen or [])))

    for tag in item["tags"]:
        why = tag_problem(tag, item, say, facts)
        if why:
            yield "근거 없는 태그", f"{tag}: {why}"

    guide = d.get("sizeGuide", "")
    missing = [s for s in sizes if s != "FREE" and not re.search(rf"(^|\D|\n){re.escape(s)}(\D|$)", guide + d.get("dimensions", ""))]
    if missing and not re.search(r"발 길이", guide):
        yield "파는 크기가 사이즈표에 없음", ", ".join(sorted(missing))
    if item["kind"] in ("패딩", "코트", "재킷"):
        medium = re.search(r"\bM 가슴둘레 (\d+)", guide)
        if medium and int(medium[1]) < 105:
            yield "겉옷 가슴둘레가 몸 치수임", f"M {medium[1]}cm"

    pieces = re.search(r"(\d+)(?:~(\d+))?(?:알|개).*?한 (?:알|개) (\d+)~(\d+)g", d.get("pieceSize", ""))
    grams = number(d.get("weight"), GRAM)
    if pieces and grams:
        low = int(pieces[1]) * int(pieces[3])
        high = int(pieces[2] or pieces[1]) * int(pieces[4])
        if not low * 0.95 <= grams <= high * 1.05:
            yield "개수와 무게가 안 맞음", f"{low}~{high}g인데 {grams}g"
    size, liters = dims(d.get("dimensions")), number(d.get("capacity"), LITER)
    if size and liters and size[0] * size[1] * size[2] / 1000 < liters:
        yield "치수보다 용량이 큼", f"{size[0] * size[1] * size[2] / 1000:.1f}L에 {liters}L"
    cabin = [s for s in re.split(r"[.\n]", say) if re.search(r"기내|비행기 ?안", s) and not re.search(r"확인|못|않|어려|안 돼|부치", s)]
    if cabin and size:
        side = sorted(size)
        if side[0] > 20 or side[1] > 40 or side[2] > 55 or sum(side) > 115:
            yield "규정과 다른 말", f"기내용이라는데 {size}, 합 {sum(size)}cm"

    electric = re.search(r"\d+V", text_of(d.get("power", "")) + text_of(d.get("spec", "")) + text_of(d.get("contents", "")))
    if (electric or item["kind"] == "타이어") and d.get("certification") == NONE:
        yield "인증 대상인데 '해당 없음'", text_of(d.get("power", d.get("spec", item["kind"])))[:40]
    foreign = re.search(r"미국산|호주|태국|중국산|수입", text_of(d.get("ingredients", "")) + text_of(d.get("origin", "")))
    if "importNotice" in d and d.get("originType") == "수입산" and d["importNotice"] == NONE:
        yield "수입산인데 수입 신고가 없음", foreign[0] if foreign else ""

    told = re.sub(r"\s", "", facts + " ".join(sorted(map(str, colors | sizes))) + item["name"]).replace(",", "")
    for value, unit in re.findall(rf"(\d[\d.,]*)\s?({UNIT})(?![a-zA-Z])", description.split("※")[0]):
        if value.replace(",", "") + unit not in told:
            yield "설명의 숫자가 칸에 없음", value + unit
    body = description.split("※")[0].strip()
    if len(body) < 300:
        yield "설명이 300자보다 짧음", f"{len(body)}자"


def look_all(items):
    """묶음 전체를 봐야 보이는 것."""
    for key in SPREAD:
        values = [text_of(i["details"][key]) for i in items if key in i["details"]]
        if len(values) >= 20:
            value, many = collections.Counter(values).most_common(1)[0]
            if many / len(values) > 0.3:
                yield "같은 값에 몰림", f"{key}: {len(values)}개 중 {many}개가 '{value[:30]}'"
    stocks = collections.Counter(o["stock"] for i in items for o in i["options"])
    if sum(stocks.values()) >= 100 and len(stocks) < sum(stocks.values()) / 5:
        yield "재고가 몇 가지 수뿐", f"{sum(stocks.values())}칸이 {len(stocks)}가지: {sorted(stocks)}"
    lines = collections.defaultdict(set)
    for item in items:
        for line in item["details"].get("sizeGuide", "").splitlines():
            measure = re.match(r"(\S+) (가슴둘레 \d+cm, 어깨 \d+cm)", line)
            if measure:
                lines[measure[0]].add(item["name"])
    same = {line: names for line, names in lines.items() if len(names) > 2}
    if same:
        line, names = max(same.items(), key=lambda pair: len(pair[1]))
        yield "사이즈표를 돌려 씀", f"'{line}'이 상품 {len(names)}개에 똑같이"
    sellers = {i.get("company") for i in items}
    if sellers == {None} or len(sellers) < len({i["domain"] for i in items}):
        yield "분야보다 회사가 적음", f"분야 {len({i['domain'] for i in items})}개, 회사 {len(sellers)}곳"
    made = collections.defaultdict(set)
    for item in items:
        if "country" in item["details"]:
            made[item.get("company")].add(re.sub(r"\(.*", "", item["details"]["country"]))
    for company, countries in made.items():
        if len(countries) > 2:
            yield "한 회사가 여러 나라에서 만듦", f"{company}: {', '.join(sorted(countries))}"
    for number, many in collections.Counter(str(i.get("id")) for i in items).items():
        if many > 1:
            yield "요청 번호가 겹침", f"{number} {many}개"
    prices = collections.Counter(i["price"] % 10000 // 1000 for i in items if i["price"] >= 10000)
    if sum(prices.values()) >= 20:
        top, many = prices.most_common(1)[0]
        if many / sum(prices.values()) > 0.6:
            yield "값의 끝자리가 한 가지", f"만 원이 넘는 상품 {sum(prices.values())}개 중 {many}개가 {top}천 원으로 끝남"
    for start in range(max(1, len(items) - 19)):
        photos = [i["photos"][0] for i in items[start:start + 20]]
        if len(set(photos)) < len(photos):
            yield "한 화면(20개)에 같은 사진", f"{start + 1}번째부터"
            break
    for name, many in collections.Counter(i["name"] for i in items).items():
        if many > 1:
            yield "이름이 같음", f"{name} {many}개"


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    parser = argparse.ArgumentParser(description="더미 상품 묶음을 가이드의 규칙으로 본다")
    parser.add_argument("products", help="상품 묶음")
    parser.add_argument("--all", action="store_true", help="걸린 것을 모두 적는다")
    options = parser.parse_args()
    items = json.loads(pathlib.Path(options.products).read_text(encoding="utf-8"))
    found = collections.defaultdict(list)
    for item in items:
        for rule, why in look(item):
            found[rule].append((item["name"], why))
    print(f"상품 {len(items)}개\n\n[상품 하나하나]")
    for rule, hits in sorted(found.items(), key=lambda pair: -len({n for n, _ in pair[1]})):
        print(f"- {rule}: 상품 {len({name for name, _ in hits})}개")
        for name, why in hits if options.all else itertools.islice(hits, 3):
            print(f"    {name} | {why}")
    print("\n[묶음 전체]")
    whole = list(look_all(items))
    for rule, why in whole:
        print(f"- {rule}: {why}")
    sys.exit(1 if found or whole else 0)


if __name__ == "__main__":
    main()
