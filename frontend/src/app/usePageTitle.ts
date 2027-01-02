import { useEffect } from "react";
import { useLocation } from "react-router";

const screens: Record<string, string> = {
  "/": "홈",
  "/live": "라이브",
  "/shop": "쇼핑",
  "/labs": "실험실",
  "/login": "로그인",
  "/signup": "회원가입",
  "/broadcasts/comparison": "방송 성과 비교",
  "/cart": "장바구니",
  "/checkout": "주문서",
  "/orders": "내 주문",
  "/wishes": "찜한 상품",
  "/me": "내 정보",
  "/payment": "결제",
  "/notifications": "알림",
  "/studio": "내 방송",
  "/studio/presenter": "AI 방송하기",
  "/studio/live": "바로 방송하기",
  "/studio/new": "방송 만들기",
  "/products": "내 상품",
  "/products/new": "상품 등록",
  "/recruitments": "모집 글",
  "/recruitments/profile": "내 소개 관리",
  "/recruitments/showhosts": "쇼호스트 찾기",
  "/recruitments/new": "모집 글 쓰기",
  "/admin": "운영 관리",
  "/demo/ai-timeline": "AI 타임라인 체험",
};

export function usePageTitle(label: string | undefined) {
  useEffect(() => {
    if (label) document.title = label + " | SALGU";
  }, [label]);
}

function labelFor(path: string) {
  if (/^\/recruitments\/showhosts\/\d+$/.test(path)) return "쇼호스트 소개";
  if (screens[path]) return screens[path];
  if (/^\/products\/\d+\/presenter$/.test(path)) return "AI 쇼호스트 방송";
  if (/^\/(broadcasts|products)\/\d+$/.test(path)) return undefined;
  if (/^\/broadcasts\/\d+\/report$/.test(path)) return "방송 리포트";
  if (/^\/profiles\/\d+$/.test(path)) return "공개 프로필";
  if (/^\/studio\/\d+$/.test(path)) return "방송 진행";
  if (/^\/recruitments\/\d+$/.test(path)) return "모집 글 상세";
  if (/^\/demo\/live\//.test(path)) return "라이브 체험";
  if (/^\/categories(\/|$)/.test(path)) return "카테고리";
  return "없는 화면";
}

/** 검색 문장은 기기에 남는 탭 기록에 넣지 않는다. 상품·시청 화면은 읽은 자료로 직접 제목을 정한다. */
export function useRouteTitle() {
  const { pathname, search } = useLocation();
  const path = pathname.replace(/\/+$/, "") || "/";
  usePageTitle(
    path === "/" && new URLSearchParams(search).get("q")?.trim()
      ? "상품 검색"
      : labelFor(path),
  );
}
