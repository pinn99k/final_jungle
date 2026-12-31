import type {
  EndReason,
  ReleasedBy,
  SpeechWarning,
  ReplayManagement,
} from "./broadcasts";
import { type ApiError, get, post } from "./client";

/** 운영 화면의 끝난 방송 하나. endNote는 운영자가 끝낸 방송이 아니면 null. */
export type EndedBroadcast = {
  id: number;
  title: string;
  endedAt: string;
  endReason: EndReason;
  endNote: string | null;
  replay: ReplayManagement;
};

/** 걸린 말 하나. 아직 풀리지 않았으면 releasedAt과 releasedBy가 null. */
export type WarningRecord = Pick<
  SpeechWarning,
  "kind" | "word" | "spokenAt"
> & {
  broadcastId: number;
  releasedAt: string | null;
  releasedBy: ReleasedBy | null;
};

/** 볼 수 없는 사람이면 목록 대신 그 까닭이 온다. */
type OrRefused<T> = T[] | "UNAUTHORIZED" | "FORBIDDEN";
export type EndedBroadcasts = OrRefused<EndedBroadcast>;

/** 까닭을 오류로 던지지 않는다. 앞서 읽은 이유가 남아 있다가 다음 요청이 연결 문제로 실패할 때 다시 보이기 때문이다. */
const getOrRefused = <T>(path: string) =>
  get<T[]>(path).catch((error: ApiError): OrRefused<T> => {
    if (error.code === "UNAUTHORIZED" || error.code === "FORBIDDEN") {
      return error.code;
    }
    throw error;
  });

export const fetchEndedBroadcasts = () =>
  getOrRefused<EndedBroadcast>("/admin/broadcasts/ended");

/** 방송 중인 방송과 최근에 끝난 방송에서 걸린 말 모두. */
export const fetchWarningRecords = () =>
  getOrRefused<WarningRecord>("/admin/broadcasts/speech-warnings");

/** endedNow가 false이면 이미 끝난 방송이라 이번에 보낸 note는 저장되지 않았다. */
export const endByOperator = (id: number, note: string) =>
  post<{ endedNow: boolean; endReason: EndReason }>(
    `/admin/broadcasts/${id}/end`,
    { note },
  );

export type SpeechSettings = {
  enabled: boolean;
  serverEnabled: boolean;
  revision: number;
};

export const fetchSpeechSettings = (signal: AbortSignal) =>
  get<SpeechSettings>("/admin/speech-settings", signal);

export const setSpeechEnabled = (enabled: boolean) =>
  post<SpeechSettings>("/admin/speech-settings", { enabled });
