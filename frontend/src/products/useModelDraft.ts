import { useMutation } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { previewModel } from "../api/products";
import { attachedModel } from "./model";

export function useModelDraft(photos: Blob[]) {
  const request = useRef<AbortController | null>(null);
  const [approved, setApproved] = useState(false);
  const [ready, setReady] = useState(false);
  const [broken, setBroken] = useState(false);
  const [order, setOrder] = useState<number[]>([]);
  const preview = useMutation({
    mutationFn: async ({
      signal,
      file,
      views,
    }: {
      signal: AbortSignal;
      file?: File;
      views: Blob[];
    }) => (file ? attachedModel(file) : previewModel(views, signal)),
    retry: false,
    networkMode: "always",
    gcTime: 0,
  });
  useEffect(() => () => request.current?.abort(), []);
  // 사진 추가·삭제·순서 변경 때 진행 중인 요청과 늦게 도착한 응답도 버린다.
  function photosChanged() {
    setOrder([]);
    clear();
  }
  function clear() {
    request.current?.abort();
    request.current = null;
    preview.reset();
    setApproved(false);
    setReady(false);
    setBroken(false);
  }
  function start(file?: File) {
    if (!photos.length || (!file && photos.length < 3)) return;
    clear();
    request.current = new AbortController();
    const views = order.length
      ? order.map((index) => photos[index])
      : photos.slice(0, 4);
    preview.mutate({ signal: request.current.signal, file, views });
  }
  const data = broken ? undefined : preview.data;
  return {
    start,
    clear,
    photosChanged,
    photos: photos.slice(0, 4),
    order,
    setOrder,
    canGenerate: photos.length >= 3,
    file: preview.variables?.file,
    ready,
    onReady: () => setReady(true),
    pending: preview.isPending || (!!data && !ready),
    error: broken || preview.isError,
    mesh: data?.mesh,
    model: approved && ready ? data?.file : undefined,
    setApproved,
    onError: () => setBroken(true),
  };
}
