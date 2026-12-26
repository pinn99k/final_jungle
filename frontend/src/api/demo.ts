import { ApiError, get } from "./client";

export type Demo = {
  /** 방송 중인 시연 방송. */
  broadcastId: number;
};

/** 시연 방송. 배포 서버에는 없는 주소라 null이 온다. */
export async function fetchDemo() {
  try {
    return await get<Demo>("/dev/demo");
  } catch (error) {
    if (error instanceof ApiError && error.code === "NOT_FOUND") return null;
    throw error;
  }
}
