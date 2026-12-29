import type { ProductKind } from "../api/products";

const FASHION_GROUPS = {
  상의: ["티셔츠", "셔츠", "니트", "맨투맨", "후드티"],
  하의: ["청바지", "슬랙스", "반바지", "치마", "레깅스"],
  아우터: ["가디건", "재킷", "코트", "패딩", "조끼"],
  "원피스·정장": ["원피스", "정장", "한복"],
  스포츠웨어: ["등산복", "골프웨어", "수영복", "트레이닝복"],
  "속옷·홈웨어": ["속옷", "잠옷", "내복"],
  신발: [
    "운동화",
    "구두",
    "부츠",
    "샌들",
    "슬리퍼",
    "장화",
    "등산화",
    "골프화",
  ],
  패션잡화: [
    "가방",
    "지갑",
    "파우치",
    "캐리어",
    "모자",
    "벨트",
    "양말",
    "장갑",
    "목도리",
    "넥타이",
    "우산",
  ],
  액세서리: [
    "반지",
    "귀걸이",
    "목걸이",
    "팔찌",
    "시계",
    "안경",
    "선글라스",
    "머리끈",
  ],
  "임부·유아복": ["임부복", "아기옷"],
};

export function fashionGroups(kinds: ProductKind[]) {
  // 종류 이름은 분야 안에서만 고유하다. 패션에는 의류, 신발, 가방·잡화가 함께 들어온다.
  const remaining = new Map<string, ProductKind[]>();
  for (const kind of kinds) {
    const matches = remaining.get(kind.name) ?? [];
    matches.push(kind);
    remaining.set(kind.name, matches);
  }
  const groups = [];
  for (const [title, names] of Object.entries(FASHION_GROUPS)) {
    const items = names.flatMap((name) => remaining.get(name) ?? []);
    if (items.length) groups.push({ title, items });
    for (const name of names) remaining.delete(name);
  }
  // 서버에 먼저 추가된 종류도 메뉴에서 바로 고를 수 있게 한다.
  if (remaining.size) {
    groups.push({ title: "기타 패션", items: [...remaining.values()].flat() });
  }
  return groups;
}
