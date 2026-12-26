import type { Role } from "./auth";
import { ApiError, get } from "./client";

export type Demo = {
  members: { id: number; nickname: string; role: Role }[];
  /** 방송 중인 시연 방송. */
  broadcastId: number;
};

/** 고를 수 있는 사람과 시연 방송. 배포 서버에는 없는 주소라 null이 온다. */
export async function fetchDemo() {
  try {
    return await get<Demo>("/dev/demo");
  } catch (error) {
    if (error instanceof ApiError && error.code === "NOT_FOUND") return null;
    throw error;
  }
}
