import { useQuery } from "@tanstack/react-query";
import { useRef, useState } from "react";
import { Link, useMatch } from "react-router";
import { productKindsQuery } from "../api/queries";
import { CATEGORIES, categoryPath } from "../products/categories";
import { fashionGroups } from "../products/fashionGroups";
import { CloseIcon, MenuIcon, NextIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";

const LINK = `flex min-h-11 items-center rounded-lg hover:bg-brand-50 motion-safe:transition-colors ${FOCUS}`;

/** 상단 바의 카테고리 버튼. 누르면 왼쪽에서 판이 열리고, 분야를 고르면 옆에 그 종류가 보인다. */
export function CategoryMenu({ className }: { className: string }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const here = useMatch("/categories/:name")?.params.name;
  const [chosen, setChosen] = useState(CATEGORIES[0][0]);
  const { data: kinds } = useQuery(productKindsQuery);
  const inside = kinds?.filter(({ category }) => category === chosen);

  const groups =
    chosen === "패션"
      ? fashionGroups(inside ?? [])
      : [{ title: "", items: inside ?? [] }];

  const open = () => {
    // 보고 있는 카테고리에서 이어서 고르게 한다.
    if (CATEGORIES.some(([name]) => name === here)) setChosen(here!);
    dialog.current?.showModal();
  };
  const close = () => dialog.current?.close();

  return (
    <>
      <button
        type="button"
        aria-haspopup="dialog"
        aria-label="카테고리"
        title="카테고리"
        onClick={open}
        className={`inline-flex size-11 items-center justify-center rounded-lg hover:bg-gray-100 ${FOCUS} ${className}`}
      >
        <MenuIcon />
        <span>카테고리</span>
      </button>
      <dialog
        ref={dialog}
        aria-labelledby="category-menu"
        onClick={({ target, currentTarget }) =>
          target === currentTarget && close()
        }
        className="category-panel m-0 h-dvh max-h-none w-[calc(100%-2.5rem)] max-w-136 bg-white text-gray-900 shadow-float transition-transform duration-200 backdrop:bg-black/45 motion-safe:starting:open:-translate-x-full"
      >
        <div className="flex h-full flex-col">
          <div className="flex min-h-14 shrink-0 items-center justify-between border-b border-gray-200 pr-2 pl-4 md:min-h-16 md:pl-6">
            <h2 id="category-menu" className="text-heading-20 font-bold">
              카테고리
            </h2>
            <button
              type="button"
              onClick={close}
              className={`flex size-11 items-center justify-center rounded-lg hover:bg-gray-100 ${FOCUS}`}
            >
              <CloseIcon />
              <span className="sr-only">닫기</span>
            </button>
          </div>
          <div className="flex min-h-0 flex-1">
            <ul className="w-[43%] shrink-0 overflow-y-auto bg-gray-50 md:w-52">
              {CATEGORIES.map(([name, picture]) => (
                <li key={name}>
                  <button
                    type="button"
                    aria-pressed={name === chosen}
                    onClick={() => setChosen(name)}
                    className={`flex min-h-13 w-full items-center gap-2 px-2 text-left text-body-14 hover:bg-brand-50 focus-visible:-outline-offset-2! aria-pressed:bg-white aria-pressed:font-bold aria-pressed:text-brand-600 md:gap-3 md:px-6 md:text-body-15 ${FOCUS}`}
                  >
                    <img
                      src={picture}
                      alt=""
                      className="size-8 max-[360px]:size-6 md:size-9"
                    />
                    {name}
                  </button>
                </li>
              ))}
            </ul>
            <div
              key={chosen}
              className="@container min-w-0 flex-1 overflow-y-auto p-2 md:p-4"
            >
              <Link
                to={categoryPath(chosen)}
                onClick={close}
                className={`${LINK} justify-between px-1 text-body-15 font-bold md:px-2`}
              >
                {chosen} 전체
                <NextIcon className="size-4" />
              </Link>
              {inside?.length === 0 && (
                <p className="px-3 py-2 text-body-14 text-gray-500">
                  아직 올라온 상품이 없어요.
                </p>
              )}
              {groups.map(({ title, items }) => (
                <div key={title} className={title ? "mt-4" : undefined}>
                  {title && (
                    <h3 className="mb-1 px-1 text-body-15 font-bold text-brand-600 md:px-2">
                      {title}
                    </h3>
                  )}
                  <ul
                    className={
                      title
                        ? "grid @min-[9rem]:grid-cols-2 @min-[17rem]:grid-cols-3"
                        : "grid md:grid-cols-2"
                    }
                  >
                    {items.map(({ id, name }) => (
                      <li key={id}>
                        <Link
                          to={categoryPath(chosen, id)}
                          onClick={close}
                          className={
                            title
                              ? `${LINK} px-1 text-body-14 md:px-2 md:text-body-15`
                              : `${LINK} px-3 text-body-15`
                          }
                        >
                          {name}
                        </Link>
                      </li>
                    ))}
                  </ul>
                </div>
              ))}
            </div>
          </div>
        </div>
      </dialog>
    </>
  );
}
