import { useQuery } from "@tanstack/react-query";
import { useRef, useState } from "react";
import { Link, useMatch } from "react-router";
import { productKindsQuery } from "../api/queries";
import { CATEGORIES, categoryPath } from "../products/categories";
import { CloseIcon, MenuIcon } from "../ui/icons";
import { FOCUS } from "../ui/parts";

const LINK = `flex min-h-11 items-center rounded-lg px-3 text-body-15 hover:bg-gray-100 ${FOCUS}`;

/** 상단 바의 카테고리 버튼. 누르면 왼쪽에서 판이 열리고, 분야를 고르면 옆에 그 종류가 보인다. */
export function CategoryMenu({ className }: { className: string }) {
  const dialog = useRef<HTMLDialogElement>(null);
  const here = useMatch("/categories/:name")?.params.name;
  const [chosen, setChosen] = useState(CATEGORIES[0][0]);
  const { data: kinds } = useQuery(productKindsQuery);
  const inside = kinds?.filter(({ category }) => category === chosen);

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
        onClick={open}
        className={`inline-flex h-11 min-w-11 items-center justify-center gap-1.5 rounded-lg text-body-15 font-medium lg:px-2 hover:bg-gray-100 dark:hover:bg-dark-raised ${FOCUS} ${className}`}
      >
        <MenuIcon />
        <span className="max-lg:sr-only">카테고리</span>
      </button>
      <dialog
        ref={dialog}
        aria-labelledby="category-menu"
        onClick={({ target, currentTarget }) =>
          target === currentTarget && close()
        }
        className="light m-0 h-dvh max-h-none w-[calc(100%-2.5rem)] max-w-136 bg-white text-gray-900 shadow-float transition-transform duration-200 backdrop:bg-black/45 motion-safe:starting:open:-translate-x-full"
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
            <ul className="w-38 shrink-0 overflow-y-auto bg-gray-50 md:w-52">
              {CATEGORIES.map(([name, picture]) => (
                <li key={name}>
                  <button
                    type="button"
                    aria-pressed={name === chosen}
                    onClick={() => setChosen(name)}
                    className={`flex min-h-12 w-full items-center gap-2 px-3 text-left text-body-14 hover:bg-gray-100 focus-visible:-outline-offset-2! aria-pressed:bg-white aria-pressed:font-bold aria-pressed:text-brand-600 md:gap-3 md:px-6 md:text-body-15 ${FOCUS}`}
                  >
                    <img
                      src={picture}
                      alt=""
                      className="size-8 mix-blend-multiply md:size-9"
                    />
                    {name}
                  </button>
                </li>
              ))}
            </ul>
            <div className="min-w-0 flex-1 overflow-y-auto p-2 md:p-4">
              <Link
                to={categoryPath(chosen)}
                onClick={close}
                className={`${LINK} font-bold`}
              >
                {chosen} 전체
              </Link>
              {inside?.length === 0 && (
                <p className="px-3 py-2 text-body-14 text-gray-500">
                  아직 올라온 상품이 없어요.
                </p>
              )}
              <ul className="grid md:grid-cols-2">
                {inside?.map(({ id, name }) => (
                  <li key={id}>
                    <Link
                      to={categoryPath(chosen, id)}
                      onClick={close}
                      className={LINK}
                    >
                      {name}
                    </Link>
                  </li>
                ))}
              </ul>
            </div>
          </div>
        </div>
      </dialog>
    </>
  );
}
