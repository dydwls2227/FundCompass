"use client";

import type { Profile } from "./types";

/**
 * 프로필은 sessionStorage에만 둔다.
 * 기획서 F13 — "비로그인 데이터는 서버 영구 저장 없이 세션 범위로 한정".
 * 탭을 닫으면 사라지고 서버에도 남지 않는다.
 */
// 입력 항목이 바뀌면 숫자를 올린다. 옛 모양의 값을 읽어 보내면 서버가 알아듣지 못한다
const KEY = "fundcompass.profile.v2";

export function saveProfile(profile: Profile) {
  sessionStorage.setItem(KEY, JSON.stringify(profile));
}

export function loadProfile(): Profile | null {
  if (typeof window === "undefined") return null;
  const raw = sessionStorage.getItem(KEY);
  return raw ? (JSON.parse(raw) as Profile) : null;
}

export function clearProfile() {
  sessionStorage.removeItem(KEY);
}
