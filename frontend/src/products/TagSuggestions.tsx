import { type MouseEvent, useState } from "react";
import { useMutation } from "@tanstack/react-query";
import type { ApiError } from "../api/client";
import {
  suggestTags,
  type ProductText,
  type TagSuggestion,
  type TagSuggestions as Suggestions,
} from "../api/products";
import { GuessBadge } from "../ui/Badges";
import { FieldError } from "../ui/Field";
import { Button } from "../ui/parts";
import { splitTags } from "./tags";

/**
 * 상품을 올리는 폼 안에 두면, 지금까지 적은 글로 태그를 권한다. 누른 것만 태그 칸에 들어간다. 추천이 늦거나 실패해도
 * 올리기를 막지 않는다.
 */
export function TagSuggestions({
  tagText,
  onTagText,
}: {
  /** 태그 칸에 적힌 글 */
  tagText: string;
  onTagText: (tagText: string) => void;
}) {
  const [noName, setNoName] = useState(false);
  const ask = useMutation<Suggestions, ApiError, ProductText>({
    mutationFn: suggestTags,
    // 기본값은 인터넷이 끊기면 실패를 알리지 않고 이어질 때까지 기다린다.
    networkMode: "always",
  });
  const tags = splitTags(tagText);

  const press = (event: MouseEvent<HTMLButtonElement>) => {
    const product = { ...read(event.currentTarget.form!), tags };
    setNoName(!product.name);
    if (product.name) ask.mutate(product);
  };

  return (
    <div className="grid gap-4">
      <Button
        tone="plain"
        className="justify-self-start"
        disabled={ask.isPending}
        onClick={press}
      >
        {ask.isPending ? "태그 고르는 중" : "태그 추천받기"}
      </Button>
      {noName && <FieldError>상품 이름을 먼저 적어 주세요.</FieldError>}
      {ask.isError && !noName && (
        <FieldError>
          {/* 적은 글이 잘못됐으면 다시 눌러도, 그대로 올려도 안 된다. */}
          {ask.error.code === "VALIDATION_ERROR"
            ? ask.error.message
            : "태그를 추천받지 못했어요. 다시 누르거나 그대로 올려도 돼요."}
        </FieldError>
      )}
      <div role="status" className="grid gap-4 empty:hidden">
        {ask.data?.kindInName && (
          <p className="text-body-14">
            이름만 보면 ‘{ask.data.kindInName}’ 같아요. 고른 종류가 맞는지
            확인해 주세요.
          </p>
        )}
        {ask.data?.tags.length === 0 && (
          <p className="text-body-14 text-gray-500">
            권할 태그를 찾지 못했어요. 이름을 자세히 적으면 더 잘 찾아요.
          </p>
        )}
        {ask.data && ask.data.tags.length > 0 && (
          <ul className="divide-y divide-gray-200 rounded-xl border border-gray-200">
            {ask.data.tags.map((suggestion) => {
              const { tag } = suggestion;
              const others = tags.filter((written) => written !== tag);
              const added = others.length < tags.length;
              return (
                <Suggested
                  key={tag}
                  {...suggestion}
                  added={added}
                  onPress={() =>
                    onTagText((added ? others : [...tags, tag]).join(", "))
                  }
                />
              );
            })}
          </ul>
        )}
      </div>
    </div>
  );
}

function Suggested({
  tag,
  evidence,
  added,
  onPress,
}: TagSuggestion & { added: boolean; onPress: () => void }) {
  return (
    <li className="flex items-center justify-between gap-3 p-4">
      <div>
        <p className="flex flex-wrap items-center gap-2 text-body-15 font-bold">
          {tag}
          {evidence === null && <GuessBadge />}
        </p>
        <p className="mt-1 line-clamp-2 text-body-14 wrap-anywhere text-gray-500">
          {evidence === null
            ? "글에는 없지만 이렇게 찾는 손님이 있을 것 같아요."
            : `적은 글: “${evidence}”`}
        </p>
      </div>
      <Button
        tone="plain"
        className="shrink-0"
        aria-label={`${tag} ${added ? "빼기" : "넣기"}`}
        onClick={onPress}
      >
        {added ? "빼기" : "넣기"}
      </Button>
    </li>
  );
}

function read(form: HTMLFormElement) {
  const fields = new FormData(form);
  const text = (name: string) => String(fields.get(name) ?? "").trim();
  return {
    name: text("name"),
    material: text("material"),
    sizeGuide: text("sizeGuide"),
    kindId: Number(text("kind")) || null,
  };
}
