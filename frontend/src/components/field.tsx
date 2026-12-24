import type { ReactNode } from "react";

export function Field({
  label, hint, optional = true, children,
}: {
  label: string; hint?: string; optional?: boolean; children: ReactNode;
}) {
  return (
    <label className="block">
      <span className="flex flex-wrap items-baseline gap-x-2">
        <span className="text-sm font-semibold text-ink">{label}</span>
        {optional && <span className="text-xs text-ink-faint">선택</span>}
      </span>
      {hint && <span className="mt-0.5 block text-xs text-ink-faint">{hint}</span>}
      <div className="mt-1.5">{children}</div>
    </label>
  );
}

/** 버튼 묶음은 label로 감싸면 안 된다. 제목을 눌렀을 때 첫 버튼이 눌린다 */
export function ChoiceGroup({
  label, hint, optional = true, options, selected, onToggle, columns = 2,
}: {
  label: string; hint?: string; optional?: boolean; columns?: 2 | 3;
  options: readonly { value: string; label?: string; hint?: string }[];
  selected: readonly string[];
  onToggle: (value: string) => void;
}) {
  return (
    <fieldset>
      <legend className="flex flex-wrap items-baseline gap-x-2">
        <span className="text-sm font-semibold text-ink">{label}</span>
        {optional && <span className="text-xs text-ink-faint">선택</span>}
      </legend>
      {hint && <p className="mt-0.5 text-xs text-ink-faint">{hint}</p>}
      <div className={`mt-1.5 grid grid-cols-2 gap-2 ${columns === 3 ? "sm:grid-cols-3" : ""}`}>
        {options.map((option) => {
          const on = selected.includes(option.value);
          return (
            <button
              type="button"
              key={option.value}
              onClick={() => onToggle(option.value)}
              aria-pressed={on}
              className={`rounded-lg border px-3 py-2.5 text-left text-sm transition ${
                on
                  ? "border-brand bg-brand text-white"
                  : "border-border bg-surface text-ink hover:border-brand/40"
              }`}
            >
              <span className="font-medium">{option.label ?? option.value}</span>
              {option.hint && (
                <span className={`mt-0.5 block text-[11px] leading-tight ${on ? "text-white/70" : "text-ink-faint"}`}>
                  {option.hint}
                </span>
              )}
            </button>
          );
        })}
      </div>
    </fieldset>
  );
}

export const inputClass =
  "w-full rounded-lg border border-border bg-surface px-3 py-2.5 text-ink " +
  "outline-none transition focus:border-brand focus:ring-2 focus:ring-brand/15 " +
  "placeholder:text-ink-faint";
