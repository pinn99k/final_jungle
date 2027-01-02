import {
  ApiError,
  csrfHeader,
  get,
  patch,
  post,
  postFiles,
  putFiles,
  readCsrfCookie,
} from "./client";
import { fetchMe, tokenOf } from "./auth";
import type { PageInfo } from "./admin";
import { readInSameSession } from "../notification/sameSession";
import {
  readMyOrdersWithGuard as readWithGuard,
  type ReadMyOrdersOptions as ReadOptions,
} from "../order/myOrdersGuard";
import {
  decodePreview,
  MAX_DRACO_BYTES,
  readProductModel,
} from "../products/model";

/** 누구나 둘러보는 목록의 상품 하나. */
export type ProductSummary = {
  id: number;
  name: string;
  imageUrl: string;
  price: number;
  /** 상품을 파는 기업. */
  companyNickname: string;
  soldOut: boolean;
  /** 이 상품이 나오는 방송 중인 방송. 없으면 null. */
  broadcastId: number | null;
};

/** nextBefore는 이어서 읽을 때 그대로 돌려보내는 자리. 더 없으면 null. */
export type ProductPage = {
  products: ProductSummary[];
  nextBefore: string | null;
};

/** TRENDING은 최근 7일 동안, POPULAR는 지금까지 산 사람이 많은 것부터다. */
export type ProductSort =
  "NEWEST" | "TRENDING" | "POPULAR" | "PRICE_LOW" | "PRICE_HIGH";

/** 고르지 않은 카테고리와 종류는 null. 순서를 고르지 않으면 최근에 올린 것부터고, 가격은 양쪽 끝도 들어간다. */
export type ProductFilter = {
  category: string | null;
  kindId: number | null;
  sort?: ProductSort;
  minPrice?: number;
  maxPrice?: number;
};

/** before는 앞서 받은 nextBefore다. 처음이면 null. */
export function fetchProducts(filter: ProductFilter, before: string | null) {
  const params = new URLSearchParams();
  Object.entries({ ...filter, before }).forEach(
    ([name, value]) =>
      value !== null && value !== undefined && params.set(name, String(value)),
  );
  return get<ProductPage>(`/products?${params}`);
}

/** 상품이 하나라도 있는 종류. domain은 '패션' 안의 의류, 신발처럼 카테고리보다 잘게 나눈 이름이다. */
export type ProductKind = {
  id: number;
  category: string;
  domain: string;
  name: string;
};

export const fetchProductKinds = () => get<ProductKind[]>("/products/kinds");

/** 기업이 적은 정보 하나. label은 '무게', value는 '1,200g'처럼 그대로 보일 말이다. */
export type Fact = { label: string; value: string };
export type AnswerFact = Fact & { verifiedAt?: string };

/** 상품 상세. */
export type ProductDetail = Omit<ProductSummary, "broadcastId"> & {
  companyId: number;
  /** 대표 사진(imageUrl) 다음에 보일 순서대로다. */
  extraImageUrls: string[];
  /**
   * 이름 곁에 보일 원산지. 원산지를 알려야 하는 먹거리가 아니면 null이다. label은 원산지를 적은 칸의 이름이고,
   * 원재료마다 달라 그 칸이 어디인지만 알리면 value가 null이다.
   */
  origin: { label: string; value: string | null } | null;
  /** 기업이 적은 설명. 적지 않았으면 null. */
  description: string | null;
  /** 파는 색과 크기, 소재처럼 손님이 고르기 전에 찾는 것. 적지 않은 것은 빠진다. */
  features: Fact[];
  /** 그 밖에 법으로 알려야 하는 것. */
  notices: Fact[];
  /** 이 상품이 나오는 방송 중인 방송. */
  broadcasts: { id: number; title: string; hostNickname: string }[];
  /** 기업이 적은 순서대로다. 나누지 않고 파는 상품이면 하나뿐이다. */
  options: OptionOnSale[];
};

export const fetchProduct = (id: number) =>
  get<ProductDetail>(`/products/${id}`);

export const productQaEnabled = () => get<boolean>("/product-qa");

export async function askProduct(
  id: number,
  question: string,
  memberId: number,
) {
  // 다른 탭에서 계정이 바뀌면 이전 사람이 적은 질문을 보내거나 뒤늦게 받은 답을 열지 않는다.
  const token = await tokenOf(memberId);
  return readInSameSession(
    token["X-XSRF-TOKEN"],
    readCsrfCookie,
    () =>
      post<{ facts: AnswerFact[] }>(
        `/products/${id}/questions`,
        { question },
        token,
      ),
    () => new ApiError("FORBIDDEN", "로그인한 계정이 바뀌었어요."),
  );
}

/** 내가 올린 상품 하나. */
export type MyProduct = {
  modelUrl?: string;
  id: number;
  name: string;
  imageUrl: string;
  price: number;
  stock: number;
};

export const fetchMyProducts = () => get<MyProduct[]>("/products/mine");

/** 내가 올린 상품에서 바꿀 수 있는 것. */
export type MyProductDetail = {
  id: number;
  name: string;
  price: number;
  /** 방송에서 팔고 있어 지금은 가격을 바꿀 수 없다. */
  priceLocked: boolean;
  options: OptionOnSale[];
};

export const fetchMyProduct = (id: number) =>
  get<MyProductDetail>(`/products/mine/${id}`);

/** 바꿀 것만 담는다. from은 바꾸기 전에 화면에 보이던 값이다. */
export type ProductChange = {
  price?: { from: number; to: number };
  stocks: { optionId: number; from: number; to: number }[];
};

/**
 * 재고는 늘리거나 줄인 만큼만 바뀐다. 그사이 팔렸으면 적은 것과 다른 수가 답에 온다. 같은 requestId로 다시 보내면 두 번
 * 바뀌지 않는다.
 */
export const changeProduct = (
  id: number,
  requestId: string,
  change: ProductChange,
) =>
  patch<MyProductDetail>(`/products/mine/${id}`, change, {
    "Idempotency-Key": requestId,
  });

export type NewProduct = {
  appeal?: { originalId: number; explanation: string };
  name: string;
  price: number;
  /** 나누지 않고 팔면 하나고, 그때 color와 size는 null이다. */
  options: ProductOption[];
  description: string;
  /** 목록에 없으면 null. */
  kindId: number | null;
  tags: string[];
  /** 종류마다 묻는 것(ProductForm)에 적은 답. 이름은 질문의 key다. */
  details: Record<string, string | { value: number; unit: string }>;
};

/** 재고를 따로 두고 파는 조합 하나. */
export type ProductOption = {
  color: string | null;
  size: string | null;
  stock: number;
};

/** 손님이 고르는 조합 하나. */
export type OptionOnSale = ProductOption & { id: number };

/** 상품을 올릴 때 묻는 것 하나. */
export type ProductQuestion = {
  key: string;
  label: string;
  type: "TEXT" | "LONG_TEXT" | "NUMBER" | "CHOICE";
  required: boolean;
  /** CHOICE에서 고를 것. 아니면 비어 있다. */
  options: string[];
  /** NUMBER의 단위. 아니면 비어 있다. */
  units: string[];
  /** 적을 것이 없을 때 고르는 말. 고를 수 없으면 null. */
  none: string | null;
  hint: string | null;
};

/** 고른 종류에 더 묻는 것. */
export type ProductForm = {
  /** 운영자가 반드시 확인해야 하는 종류는 false다. */
  automaticApproval: boolean;
  /** 묻는 것이 같은 종류를 묶은 이름. '겉옷' */
  name: string;
  /** 알려야 한다고 정한 법의 이름. */
  basis: string;
  /** 색으로 나눠 팔 수 있는 종류에만 있다. */
  color: { label: string; required: boolean } | null;
  /** 크기로 나눠 팔 수 있는 종류에서 눌러 고를 크기. 여기에 없는 크기도 적을 수 있다. */
  sizes: string[] | null;
  /** 비워도 되는 것. */
  features: ProductQuestion[];
  /** 법으로 알려야 하는 것. 하나라도 비면 서버가 받지 않는다. */
  notices: ProductQuestion[];
};

/** kindId가 null이면 어느 상품에나 묻는 것이 온다. */
export const fetchProductForm = (kindId: number | null) =>
  get<ProductForm>(`/products/form${kindId ? `?kindId=${kindId}` : ""}`);

/** 상품을 올릴 때 고르는 목록. */
export type ProductChoices = {
  /** words는 그 종류를 부르는 다른 말. '과일'에 "딸기"가 있다. */
  kinds: { id: number; domain: string; name: string; words: string[] }[];
  colors: string[];
};

export const fetchProductChoices = () =>
  get<ProductChoices>("/products/choices");

/** 고른 종류의 상품에 많이 다는 태그. 많이 다는 것부터 열 개까지다. */
export const fetchPopularTags = (kindId: number) =>
  get<string[]>(`/products/popular-tags?kindId=${kindId}`);

/** 글에서 태그를 찾으려고 보내는, 지금까지 적은 것. */
export type ProductText = Pick<NewProduct, "name" | "kindId" | "tags"> & {
  material: string;
  sizeGuide: string;
};

/** evidence는 상품 글에서 근거가 된 부분. */
export type TagSuggestion = { tag: string; evidence: string };

export type TagSuggestions = {
  tags: TagSuggestion[];
  /** 이름이 고른 종류와 다르게 읽힐 때 그 종류. */
  kindInName: string | null;
};

/** 저장하는 것이 없어 몇 번 불러도 된다. */
export const suggestTags = (product: ProductText) =>
  post<TagSuggestions>("/products/tag-suggestions", product);

/** images는 한 장이 1MB를 넘지 않는 JPEG이고, 첫 장이 대표 사진이다. 같은 requestId로 다시 보내면 새로 만들지 않고 처음의 답이 온다. */
export function addProduct(
  requestId: string,
  product: NewProduct,
  images: Blob[],
  model?: Blob,
) {
  const parts = new FormData();
  parts.append(
    "product",
    new Blob([JSON.stringify(product)], { type: "application/json" }),
  );
  images.forEach((image) => parts.append("images", image, "photo.jpg"));
  if (model) parts.append("model", model, "product.glb");
  return postFiles<MyProduct | Submission>("/products", parts, {
    "Idempotency-Key": requestId,
  });
}

export const holdCategories = {
  MISLEADING: "허위 정보",
  IMAGE_MISMATCH: "이미지 불일치",
  PROHIBITED: "판매 금지",
  OTHER: "기타",
} as const;
export type HoldCategory = keyof typeof holdCategories;
type HoldStatus = "PENDING" | "KEPT" | "RESTORED";

export async function appealHold(
  companyId: number,
  actionId: number,
  explanation: string,
  photos: Blob[],
) {
  const token = await tokenOf(companyId);
  const parts = new FormData();
  parts.append(
    "appeal",
    new Blob([JSON.stringify({ explanation })], { type: "application/json" }),
  );
  photos.forEach((photo) => parts.append("images", photo, "evidence.jpg"));
  return postFiles<null>(
    `/products/mine/holds/${actionId}/appeal`,
    parts,
    token,
  );
}

export type Submission = {
  holdActionId?: number;
  category?: HoldCategory;
  holdAppealStatus?: HoldStatus;
  holdAppealReason?: string;
  submissionId: number;
  name: string;
  status: "PENDING" | "REJECTED" | "HELD" | "APPROVED";
  originalId?: number;
  originalReason?: string;
  approvalReason?: string;
  reason: string | null;
  createdAt: string;
};

export type PendingProduct = {
  appeal?: {
    originalId: number;
    originalName: string;
    originalReason: string;
    explanation: string;
  } | null;
  id: number;
  name: string;
  seller: string;
  kind: string | null;
  price: number;
  description: string | null;
  tags: string[];
  options: NewProduct["options"];
  facts: Pick<ProductDetail, "origin" | "features" | "notices">;
  photoCount: number;
  verdict:
    | "ANIMAL"
    | "MISMATCH"
    | "UNCERTAIN"
    | "UNAVAILABLE"
    | "PROHIBITED"
    | "RESTRICTED"
    | "QUALITY";
  createdAt: string;
};
// 다른 탭에서 계정이 바뀐 사이 도착한 비공개 목록은 화면에 넘기지 않는다.
function readReviews<T>(path: string, memberId: number, options: ReadOptions) {
  return readWithGuard(
    memberId,
    {
      readToken: readCsrfCookie,
      ensureToken: async () =>
        (await csrfHeader())["X-XSRF-TOKEN"] || undefined,
      fetchMe,
      fetchPage: (signal) => get<T>(path, signal),
      createError: (code, message) => new ApiError(code, message),
    },
    options,
  );
}

export const fetchSubmissions = (
  companyId: number,
  before: number | null,
  options: ReadOptions,
) =>
  readReviews<{
    submissions: (Omit<Submission, "submissionId"> & {
      submissionId: number | null;
      productId?: number | null;
    })[];
    nextBefore: number | null;
  }>(
    `/products/mine/submissions${before === null ? "" : "?before=" + before}`,
    companyId,
    options,
  );
export type ReviewStatus =
  "PUBLISHED" | "PENDING" | "AI" | "HELD" | "MANUAL" | "REJECTED";

export type ReviewedProduct = Pick<
  PendingProduct,
  "name" | "seller" | "createdAt"
> & {
  id: number | null;
  verdict: PendingProduct["verdict"] | "MATCH" | null;
  decidedAt: string | null;
  reviewer: string | null;
  reason: string | null;
  productId: number | null;
  originalId?: number;
  approvalReason?: string;
  lastAction: ReviewAction | null;
};

export type ReviewAction = {
  category?: HoldCategory;
  appeal?: {
    status: HoldStatus;
    explanation: string;
    photoCount: number;
    createdAt: string;
    reason: string | null;
    reviewer: string | null;
    decidedAt: string | null;
  };
  id: number;
  reviewer: string;
  createdAt: string;
  decision: "HOLD" | "RESTORE";
  reason: string;
};

export const fetchReviewActions = (
  adminId: number,
  id: number,
  before: number | null,
  options: ReadOptions,
) =>
  readReviews<{ items: ReviewAction[]; nextBefore: number | null }>(
    `/admin/products/${id}/actions` +
      (before === null ? "" : "?before=" + before),
    adminId,
    options,
  );

export async function changePublication(
  adminId: number,
  id: number,
  decision: ReviewAction["decision"] | "KEEP" | "LIFT",
  reason: string,
  lastActionId: number,
  category?: HoldCategory,
) {
  const token = await tokenOf(adminId);
  return post<null>(
    `/admin/products/${id}/actions`,
    { decision, reason, lastActionId, category },
    token,
  );
}

export type ReviewDetails = Pick<
  PendingProduct,
  "kind" | "price" | "description" | "tags" | "options" | "facts" | "photoCount"
> & { photoUrls?: string[] };

export const fetchReviewDetails = (
  adminId: number,
  id: number,
  options: ReadOptions,
) => readReviews<ReviewDetails>(`/admin/products/${id}`, adminId, options);

type ReviewPage = {
  items: (PendingProduct | ReviewedProduct)[];
  pagination: PageInfo;
};

export async function fetchProductReviews(
  adminId: number,
  status: ReviewStatus,
  query: string,
  page: number,
  options: ReadOptions,
): Promise<ReviewPage> {
  const params = new URLSearchParams({ page: String(page) });
  if (query) params.set("q", query);
  if (status !== "PENDING") params.set("status", status);
  const path =
    status === "PENDING"
      ? "/admin/product-submissions"
      : "/admin/product-submissions/history";
  const result = await readReviews<ReviewPage>(
    path + "?" + params,
    adminId,
    options,
  );
  if (!result.pagination)
    throw new ApiError(
      "BAD_RESPONSE",
      "운영 콘솔을 업데이트하고 있어요. 잠시 뒤 다시 시도해 주세요.",
    );
  return result;
}

export async function decideProduct(
  adminId: number,
  id: number,
  decision: "APPROVE" | "REJECT",
  reason?: string,
) {
  const token = await tokenOf(adminId);
  return post<null>(
    `/admin/product-submissions/${id}`,
    { decision, reason },
    token,
  );
}

export function attachProductModel(id: number, file: Blob) {
  const parts = new FormData();
  parts.append("model", file, "product.glb");
  return putFiles<null>(`/products/${id}/model`, parts);
}

export async function previewModel(
  photos: Blob[],
  signal: AbortSignal,
  silhouette = false,
) {
  const form = new FormData();
  photos
    .slice(0, 4)
    .forEach((photo) => form.append("images", photo, "photo.jpg"));
  const { model } = await postFiles<{ model: string }>(
    silhouette
      ? "/products/model-preview?silhouette=true"
      : "/products/model-preview",
    form,
    {},
    AbortSignal.any([signal, AbortSignal.timeout(210_000)]),
  );
  return decodePreview(model);
}

/** 사진처럼 JSON 봉투 없이 파일을 받는다. */
export async function fetchProductModel(url: string, signal: AbortSignal) {
  if (
    !/^\/api\/products\/images\/[0-9a-f-]+\?format=glb(&broadcastId=\d+)?$/i.test(
      url,
    )
  )
    throw new Error("3D 주소를 확인해 주세요.");
  const response = await fetch(url, {
    mode: "same-origin",
    redirect: "error",
    signal: AbortSignal.any([signal, AbortSignal.timeout(10_000)]),
  });
  if (
    !response.ok ||
    Number(response.headers.get("Content-Length")) > MAX_DRACO_BYTES
  ) {
    throw new Error("상품 3D를 불러오지 못했어요.");
  }
  return readProductModel(await response.arrayBuffer());
}

export function presenterVoice(text: string, signal: AbortSignal) {
  return post<{ audio: string }>(
    "/products/presenter-voice",
    { text },
    {},
    { signal: AbortSignal.any([signal, AbortSignal.timeout(25_000)]) },
  );
}

export async function rebuildForShow(urls: string[], signal: AbortSignal) {
  const photos = await Promise.all(
    urls.map(async (url) => {
      if (!/^\/api\/products\/images\/[a-f0-9-]+(\?model=1)?$/i.test(url))
        throw new Error("등록 사진만 쓸 수 있어요.");
      const response = await fetch(url, {
        mode: "same-origin",
        redirect: "error",
        signal: AbortSignal.any([signal, AbortSignal.timeout(10_000)]),
      });
      if (!response.ok) throw new Error("상품 사진을 불러오지 못했어요.");
      return response.blob();
    }),
  );
  return previewModel(photos, signal, true);
}
