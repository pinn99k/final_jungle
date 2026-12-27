"""예시 상품 사진 100장을 원본 주소에서 받아 정사각형으로 자르고 photos/에 1000px로 둔다.

사진: Amazon Berkeley Objects, (c) Amazon.com, CC BY 4.0. photos.json은 원본 주소와 자를 자리(왼쪽, 위, 한 변)다.
"""
import io
import json
import pathlib
import urllib.request
from concurrent.futures import ThreadPoolExecutor

from PIL import Image, ImageOps

HERE = pathlib.Path(__file__).resolve().parent
OUT = HERE / "photos"


def fetch(item):
    name, (url, x, y, side) = item
    target = OUT / name
    if target.exists():
        return
    with urllib.request.urlopen(url, timeout=60) as response:
        photo = ImageOps.exif_transpose(Image.open(io.BytesIO(response.read())))
    box = photo.convert("RGB").crop((x, y, x + side, y + side))
    box.resize((1000, 1000), Image.Resampling.LANCZOS).save(target, quality=85)


OUT.mkdir(exist_ok=True)
photos = json.loads((HERE / "photos.json").read_text(encoding="utf-8"))
with ThreadPoolExecutor(8) as pool:
    list(pool.map(fetch, photos.items()))
print(f"사진 {len(list(OUT.glob('*.jpg')))}장")
