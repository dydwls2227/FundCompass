"use client";

import Link from "next/link";
import { useRef, useState } from "react";
import { VerdictBadge } from "@/components/verdict";
import { ApiError, askProgram, findPrograms } from "@/lib/api";
import type { ChatMessage, ChatResponse, Profile } from "@/lib/types";

const MAX_QUESTION = 200;
const MAX_HISTORY = 6;

interface Turn {
  id: number;
  question: string;
  response?: ChatResponse;
  error?: string;
}

/** 브라우저가 들고 있던 대화를 함께 보낸다. 서버는 아무것도 저장하지 않는다 */
function toHistory(turns: Turn[]): ChatMessage[] {
  return turns
    .flatMap((t): ChatMessage[] =>
      t.response?.status === "ANSWERED" && t.response.answer
        ? [{ role: "USER", content: t.question }, { role: "ASSISTANT", content: t.response.answer }]
        : [],
    )
    .slice(-MAX_HISTORY);
}

/**
 * programId가 있으면 그 공고에 대해 묻고, 없으면 신청을 검토할 수 있는 공고 전체에서 찾는다.
 */
export function Chat({
  profile, programId, examples,
}: { profile: Profile; programId?: number; examples: string[] }) {
  const [turns, setTurns] = useState<Turn[]>([]);
  const [question, setQuestion] = useState("");
  const [pending, setPending] = useState(false);
  const nextId = useRef(0);

  async function send(text: string) {
    const trimmed = text.trim();
    if (!trimmed || pending) return;
    const id = nextId.current++;
    const history = toHistory(turns);
    setTurns((prev) => [...prev, { id, question: trimmed }]);
    setQuestion("");
    setPending(true);
    const update = (patch: Partial<Turn>) =>
      setTurns((prev) => prev.map((t) => (t.id === id ? { ...t, ...patch } : t)));
    try {
      update({
        response: programId == null
          ? await findPrograms(profile, trimmed, history)
          : await askProgram(programId, profile, trimmed, history),
      });
    } catch (e) {
      update({
        error: e instanceof ApiError && e.status === 429
          ? "질문이 너무 잦아요. 1분 뒤에 다시 시도해 주세요."
          : "답을 받지 못했어요. 잠시 뒤에 다시 시도해 주세요.",
      });
    } finally {
      setPending(false);
    }
  }

  return (
    <div>
      {turns.length === 0 && (
        <ul className="mt-3 flex flex-wrap gap-2">
          {examples.map((e) => (
            <li key={e}>
              <button
                type="button"
                onClick={() => void send(e)}
                className="rounded-full border border-border px-3 py-1.5 text-sm text-ink-soft transition hover:border-brand/40"
              >
                {e}
              </button>
            </li>
          ))}
        </ul>
      )}

      <ol className="mt-3 space-y-5" aria-live="polite">
        {turns.map((t) => (
          <li key={t.id}>
            <p className="ml-auto w-fit max-w-[85%] rounded-2xl bg-brand-soft px-4 py-2.5 text-[15px] text-brand">
              {t.question}
            </p>
            {t.response ? <Answer response={t.response} linkPrograms={programId == null} />
              : t.error ? <p className="mt-3 text-sm text-warn">{t.error}</p>
              : <p className="mt-3 animate-pulse text-sm text-ink-faint">공고문을 찾아보고 있어요…</p>}
          </li>
        ))}
      </ol>

      <form
        className="mt-4 flex gap-2"
        onSubmit={(e) => {
          e.preventDefault();
          void send(question);
        }}
      >
        <input
          value={question}
          onChange={(e) => setQuestion(e.target.value)}
          maxLength={MAX_QUESTION}
          aria-label="질문"
          placeholder="궁금한 점을 물어보세요"
          className="min-w-0 flex-1 rounded-xl border border-border bg-surface px-3.5 py-2.5 text-[15px] text-ink placeholder:text-ink-faint focus:border-brand focus:outline-none"
        />
        <button
          type="submit"
          disabled={pending || !question.trim()}
          className="shrink-0 rounded-xl bg-brand px-4 py-2.5 text-sm font-semibold text-white transition hover:opacity-90 disabled:opacity-40"
        >
          보내기
        </button>
      </form>
      <p className="mt-2 text-xs leading-relaxed text-ink-faint">
        질문은 답을 만들기 위해 외부 AI(Google Gemini)로 전송되고 저장하지 않아요. 이름·연락처 같은 개인정보는 쓰지 마세요.
      </p>
    </div>
  );
}

function Answer({ response, linkPrograms }: { response: ChatResponse; linkPrograms: boolean }) {
  return (
    <div className="mt-3">
      <p className="whitespace-pre-line text-[15px] leading-relaxed text-ink">{response.answer}</p>

      {linkPrograms && response.programs.length > 0 && (
        <ul className="mt-3 space-y-2">
          {response.programs.map((p) => (
            <li key={p.programId}>
              <Link
                href={`/programs/${p.programId}`}
                className="flex items-start justify-between gap-3 rounded-xl border border-border px-3.5 py-2.5 transition hover:border-brand/40"
              >
                <span className="text-sm font-semibold leading-snug text-ink">{p.name}</span>
                <VerdictBadge verdict={p.verdict} />
              </Link>
            </li>
          ))}
        </ul>
      )}

      {response.citations.length > 0 && (
        <details className="mt-3" open={response.status === "SOURCE_ONLY"}>
          <summary className="cursor-pointer text-xs text-ink-faint hover:text-ink-soft">
            근거 {response.citations.length}개 보기
          </summary>
          <ul className="mt-2 space-y-3">
            {response.citations.map((c, i) => (
              <li key={i} className="border-l-2 border-border pl-3 text-xs leading-relaxed text-ink-soft">
                <p className="text-ink-faint">
                  {[linkPrograms ? c.programName : null, c.heading].filter(Boolean).join(" · ") || "공고문"}
                </p>
                <blockquote className="whitespace-pre-line">{c.quote}</blockquote>
              </li>
            ))}
          </ul>
        </details>
      )}
    </div>
  );
}
