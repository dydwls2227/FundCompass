"use client";

import { useRouter } from "next/navigation";
import { useEffect, useState } from "react";
import { ChoiceGroup, Field, inputClass } from "@/components/field";
import { Page } from "@/components/shell";
import {
  BUSINESS_SCALES, CERTIFICATIONS, LEGAL_FORMS, PROVINCES, REVENUE_BANDS,
} from "@/lib/options";
import { loadProfile, saveProfile } from "@/lib/profile";
import type { FounderStage, Profile, RevenueBand } from "@/lib/types";

export default function Onboarding() {
  const router = useRouter();
  const [form, setForm] = useState<Profile>({});
  const [more, setMore] = useState(false);

  // "조건 수정"으로 돌아왔을 때 처음부터 다시 적지 않게 한다.
  // sessionStorage는 서버에 없으므로 첫 화면을 그린 뒤에 읽는다
  useEffect(() => {
    const saved = loadProfile();
    // eslint-disable-next-line react-hooks/set-state-in-effect
    if (saved) setForm(saved);
  }, []);

  function submit(e: React.FormEvent) {
    e.preventDefault();
    // 창업 전으로 바꾸면 앞서 적은 창업일·매출은 의미가 없다. 화면에서 사라진 값은 보내지 않는다
    saveProfile(form.founderStage === "PRE_FOUNDER"
      ? { ...form, foundedOn: null, revenueBand: null, employeeCount: null, businessTypes: [] }
      : form);
    router.push("/results");
  }

  const set = <K extends keyof Profile>(key: K, value: Profile[K]) =>
    setForm((prev) => ({ ...prev, [key]: value }));

  const types = form.businessTypes ?? [];
  const toggleType = (value: string) =>
    set("businessTypes", types.includes(value) ? types.filter((t) => t !== value) : [...types, value]);

  /** 규모와 형태는 하나만 고른다. 같은 묶음의 다른 값은 뺀다 */
  const pickOne = (group: readonly { value: string }[]) => (value: string) => {
    const others = types.filter((t) => !group.some((g) => g.value === t));
    set("businessTypes", types.includes(value) ? others : [...others, value]);
  };
  const founded = form.founderStage === "FOUNDED";

  return (
    <Page>
      <section className="mb-8">
        <h1 className="text-2xl font-bold leading-snug tracking-tight text-ink sm:text-3xl">
          청년 창업자가 받을 수 있는
          <br />
          지원사업만 골라 드립니다
        </h1>
        <p className="mt-3 text-ink-soft">
          나이, 창업 단계, 지역을 입력하면 공고문의 신청 자격과 하나씩 비교해
          신청할 수 있는지 근거와 함께 알려드립니다.
        </p>
      </section>

      <form onSubmit={submit} className="space-y-5 rounded-2xl border border-border bg-surface p-5 sm:p-6">
        <div className="rounded-lg bg-brand-soft px-4 py-3 text-sm text-brand">
          모르는 항목은 비워 두세요. 비운 조건은 “확인 필요”로 알려드립니다.
        </div>

        <ChoiceGroup
          label="창업 단계"
          optional={false}
          options={[
            { value: "PRE_FOUNDER", label: "예비창업", hint: "아직 사업자등록 전" },
            { value: "FOUNDED", label: "창업함", hint: "사업자등록을 마침" },
          ]}
          selected={form.founderStage ? [form.founderStage] : []}
          onToggle={(v) => set("founderStage", form.founderStage === v ? null : (v as FounderStage))}
        />

        <div className="grid gap-4 sm:grid-cols-2">
          <Field label="대표자 생년월" hint="나이 조건 판정에만 씁니다. 일은 받지 않습니다">
            <input
              type="month"
              className={inputClass}
              placeholder="예) 1995-03"
              pattern="[0-9]{4}-[0-9]{2}"
              value={form.birthYearMonth ?? ""}
              onChange={(e) => set("birthYearMonth", e.target.value || null)}
            />
          </Field>
          {founded && (
            <Field label="창업일" hint="사업자등록증의 개업일 (법인은 설립등기일)">
              <input
                type="date"
                className={inputClass}
                value={form.foundedOn ?? ""}
                onChange={(e) => set("foundedOn", e.target.value || null)}
              />
            </Field>
          )}
        </div>

        {founded && (
          <>
            <ChoiceGroup
              label="사업자 규모"
              hint="해당하는 것 중 가장 작은 규모를 골라 주세요"
              options={BUSINESS_SCALES}
              selected={types}
              onToggle={pickOne(BUSINESS_SCALES)}
            />
            <ChoiceGroup
              label="사업자 형태"
              options={LEGAL_FORMS}
              selected={types}
              onToggle={pickOne(LEGAL_FORMS)}
            />
          </>
        )}

        <div className="grid gap-4 sm:grid-cols-2">
          <Field label={founded ? "사업장 시·도" : "시·도"} optional={false}>
            <select
              className={inputClass}
              value={form.province ?? ""}
              onChange={(e) => set("province", e.target.value || null)}
            >
              <option value="">선택하세요</option>
              {PROVINCES.map((p) => (
                <option key={p} value={p}>{p}</option>
              ))}
            </select>
          </Field>
          <Field label="시·군·구" hint="지자체 사업 판정에 쓰입니다">
            <input
              className={inputClass}
              placeholder="예) 포항시"
              value={form.city ?? ""}
              onChange={(e) => set("city", e.target.value || null)}
            />
          </Field>
        </div>

        <Field label="어떤 자금이 필요하세요?" hint="받을 수 있는 공고 중 관련 높은 순으로 보여드립니다. 판정에는 영향을 주지 않습니다">
          <textarea
            rows={2}
            maxLength={200}
            className={`${inputClass} resize-none`}
            placeholder="예) 카페 인테리어 리모델링 자금, 온라인 판로 개척"
            value={form.needs ?? ""}
            onChange={(e) => set("needs", e.target.value || null)}
          />
        </Field>

        {founded && (
          <button
            type="button"
            onClick={() => setMore((v) => !v)}
            className="text-sm font-medium text-brand underline-offset-4 hover:underline"
          >
            {more ? "추가 정보 접기" : "추가 정보 입력하기 (매출·고용·인증)"}
          </button>
        )}

        {founded && more && (
          <div className="grid gap-4 border-t border-border pt-5 sm:grid-cols-2">
            <Field label="상시근로자 수">
              <input
                type="number"
                min={0}
                inputMode="numeric"
                className={inputClass}
                placeholder="예) 3"
                value={form.employeeCount ?? ""}
                onChange={(e) =>
                  set("employeeCount", e.target.value === "" ? null : Number(e.target.value))
                }
              />
            </Field>
            <Field label="연매출 구간" hint="정확한 금액은 받지 않습니다">
              <select
                className={inputClass}
                value={form.revenueBand ?? ""}
                onChange={(e) => set("revenueBand", (e.target.value || null) as RevenueBand | null)}
              >
                <option value="">선택하세요</option>
                {REVENUE_BANDS.map((b) => (
                  <option key={b.value} value={b.value}>{b.label}</option>
                ))}
              </select>
            </Field>
            <div className="sm:col-span-2">
              <ChoiceGroup
                label="보유 인증"
                columns={3}
                options={CERTIFICATIONS}
                selected={types}
                onToggle={toggleType}
              />
            </div>
          </div>
        )}

        <button
          type="submit"
          className="w-full rounded-xl bg-brand px-4 py-3.5 font-semibold text-white transition hover:opacity-90 active:opacity-80"
        >
          지원사업 찾기
        </button>

        <p className="text-center text-xs leading-relaxed text-ink-faint">
          입력한 정보는 서버에 저장되지 않습니다. 판정에만 쓰이고 브라우저 탭을 닫으면 사라집니다.
        </p>
      </form>
    </Page>
  );
}
