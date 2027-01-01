import { readInSameSession } from "../notification/sameSession";
import { tokenOf } from "./auth";
import {
  ApiError,
  get,
  post,
  put,
  readCsrfCookie,
  remove as del,
} from "./client";

/** 저장한 배송지 하나. */
export type Address = AddressInput & {
  id: number;
  /** 내용을 고칠 때마다 늘어난다. */
  version: number;
};

export type AddressInput = {
  recipient: string;
  /** 숫자만. */
  phone: string;
  zonecode: string;
  address: string;
  /** 없으면 빈 글. */
  detail: string;
  isDefault: boolean;
};

/** 주문에 보내는 받는 곳. 화면에서 본 배송지의 번호와 버전이다. */
export type Delivery = { addressId: number; version: number };

/** memberId의 것. 기본이 먼저다. */
export async function fetchAddresses(memberId: number, signal: AbortSignal) {
  const token = (await tokenOf(memberId))["X-XSRF-TOKEN"];
  return readInSameSession(
    token,
    readCsrfCookie,
    () => get<Address[]>("/addresses", signal),
    () => new ApiError("FORBIDDEN", "로그인한 계정이 바뀌었어요."),
  );
}

/** 똑같은 주소가 있으면 새로 만들지 않고 그것을 준다. */
export const addAddress = async (memberId: number, input: AddressInput) =>
  post<Address>("/addresses", input, await tokenOf(memberId));

/** version은 고치기 시작할 때 본 것이다. 그사이 고쳤으면 ADDRESS_CHANGED로 실패한다. */
export const changeAddress = async (
  memberId: number,
  id: number,
  input: AddressInput,
  version: number,
) =>
  put<Address>(
    `/addresses/${id}`,
    { ...input, version },
    await tokenOf(memberId),
  );

export const setDefaultAddress = async (memberId: number, id: number) =>
  put<Address>(`/addresses/${id}/default`, undefined, await tokenOf(memberId));

export const removeAddress = async (
  memberId: number,
  id: number,
  version: number,
) => del<null>(`/addresses/${id}?version=${version}`, await tokenOf(memberId));
