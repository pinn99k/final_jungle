import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect } from "react";
import { Link, useLocation } from "react-router";
import type { ApiError } from "../api/client";
import { wishNoticeQuery } from "../api/queries";
import { useFromHere } from "../auth/useFromHere";
import { useNotificationSession } from "../notification/useNotificationSession";
import { BAR_ACTION, Bar } from "../ui/Bar";
import { setWishNotice } from "./useWish";

/** 비로그인 찜 안내와 찜 실패 안내를 화면 아래 띠로 보여 준다. 화면당 1회만 세션 변경을 구독한다. */
export function WishBar() {
  useNotificationSession();
  const client = useQueryClient();
  const { pathname, search } = useLocation();
  const fromHere = useFromHere();
  const { data: notice } = useQuery(wishNoticeQuery);

  // 다른 화면으로 이동하면 앞 화면에서 띄운 찜 안내 띠를 지운다.
  useEffect(() => {
    setWishNotice(client, null);
  }, [client, pathname, search]);

  if (!notice) return null;

  if (notice.kind === "login") {
    return (
      <Bar
        action={
          <Link to="/login" state={fromHere} className={BAR_ACTION}>
            로그인
          </Link>
        }
      >
        로그인하면 찜할 수 있어요
      </Bar>
    );
  }

  const { error } = notice;
  const showWishesLink =
    error.code === "WISH_LIMIT_EXCEEDED" && pathname !== "/wishes";
  return (
    <Bar
      action={
        showWishesLink && (
          <Link to="/wishes" className={BAR_ACTION}>
            찜한 상품 보기
          </Link>
        )
      }
    >
      {failure(error)}
    </Bar>
  );
}

function failure({ code }: ApiError) {
  switch (code) {
    case "WISH_LIMIT_EXCEEDED":
      return "최대 500개까지 찜할 수 있어요. 찜한 상품에서 정리해 주세요.";
    case "FORBIDDEN":
      return "다른 탭에서 계정이 바뀌어 반영하지 않았어요. 화면을 새로 고쳐 주세요";
    case "NOT_FOUND":
      return "지금은 찜할 수 없는 상품이에요";
    default:
      return "찜을 반영하지 못했어요. 다시 눌러 주세요";
  }
}
