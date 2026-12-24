import React, { useState } from 'react';
import { Sparkles, Send, ShieldCheck, ChevronDown, ChevronUp } from 'lucide-react';
import { api, getApiError } from '../api/client';
import { StatusBadge } from './StatusBadge';

const QUICK_PROMPTS = [
  'Where is my order?',
  'Why is my order late?',
  'When will my order arrive?',
  'What is my current delivery status?',
];

export function SupportChat({ orderId }) {
  const [question, setQuestion] = useState('');
  const [conversationId, setConversationId] = useState(null);
  const [messages, setMessages] = useState([]);
  const [loading, setLoading] = useState(false);
  const [openEvidenceIdx, setOpenEvidenceIdx] = useState(null);

  async function ask(text) {
    const trimmed = text.trim();
    if (!trimmed || loading) return;
    setMessages((m) => [...m, { role: 'USER', text: trimmed }]);
    setQuestion('');
    setLoading(true);
    try {
      const { data } = await api.post('/api/support/ask', {
        order_id: orderId || undefined,
        conversation_id: conversationId || undefined,
        question: trimmed,
      });
      setConversationId(data.conversation_id);
      setMessages((m) => [
        ...m,
        {
          role: 'ASSISTANT',
          text: data.answer,
          delayCategory: data.delay_category,
          provider: data.provider,
          evidence: data.tool_evidence || [],
        },
      ]);
    } catch (err) {
      setMessages((m) => [
        ...m,
        { role: 'ASSISTANT', text: getApiError(err, 'Support is temporarily unavailable.'), isError: true },
      ]);
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="flex flex-col h-full bg-white rounded-3xl border border-stone-200/80 shadow-card overflow-hidden">
      <div className="px-5 py-4 border-b border-stone-100 flex items-center justify-between">
        <div className="flex items-center gap-2.5">
          <div className="w-8 h-8 rounded-xl bg-brand-50 text-brand-600 flex items-center justify-center">
            <Sparkles className="w-4 h-4" />
          </div>
          <div>
            <h3 className="text-sm font-bold text-ink leading-none">Tomato Concierge</h3>
            <p className="text-[11px] text-stone-500 mt-1 flex items-center gap-1">
              <ShieldCheck className="w-3 h-3 text-emerald-600" /> Tool-grounded • Zero hallucinations
            </p>
          </div>
        </div>
      </div>

      <div className="flex-1 overflow-y-auto px-5 py-4 space-y-3 min-h-[220px] max-h-[340px]">
        {messages.length === 0 && (
          <div className="space-y-3">
            <p className="text-xs text-stone-500 leading-relaxed">
              Ask about your live delivery status, ETA, or delays. Every answer is verified against real database and Redis telemetry.
            </p>
            <div className="flex flex-wrap gap-1.5">
              {QUICK_PROMPTS.map((prompt) => (
                <button
                  key={prompt}
                  onClick={() => ask(prompt)}
                  className="text-xs font-medium px-3 py-1.5 rounded-full bg-stone-50 hover:bg-brand-50 hover:text-brand-700 border border-stone-200 hover:border-brand-200 text-stone-700 transition-colors"
                >
                  {prompt}
                </button>
              ))}
            </div>
          </div>
        )}

        {messages.map((msg, idx) => (
          <div key={idx} className={`flex flex-col ${msg.role === 'USER' ? 'items-end' : 'items-start'}`}>
            <div
              className={`max-w-[90%] rounded-2xl px-3.5 py-2.5 text-sm leading-relaxed ${
                msg.role === 'USER'
                  ? 'bg-ink text-white rounded-br-md'
                  : msg.isError
                    ? 'bg-brand-50 text-brand-700 border border-brand-200 rounded-bl-md'
                    : 'bg-stone-50 text-ink border border-stone-200/80 rounded-bl-md'
              }`}
            >
              {msg.text}
            </div>

            {msg.role === 'ASSISTANT' && !msg.isError && (
              <div className="mt-1.5 flex items-center gap-2 flex-wrap">
                {msg.delayCategory && msg.delayCategory !== 'NONE' && (
                  <StatusBadge value={msg.delayCategory} />
                )}
                {msg.evidence?.length > 0 && (
                  <button
                    onClick={() => setOpenEvidenceIdx(openEvidenceIdx === idx ? null : idx)}
                    className="inline-flex items-center gap-1 text-[11px] font-medium text-stone-500 hover:text-ink"
                  >
                    {msg.evidence.length} verified tool calls
                    {openEvidenceIdx === idx ? <ChevronUp className="w-3 h-3" /> : <ChevronDown className="w-3 h-3" />}
                  </button>
                )}
              </div>
            )}

            {openEvidenceIdx === idx && msg.evidence && (
              <div className="mt-2 w-full rounded-xl bg-zinc-950 text-zinc-200 p-3 text-[11px] font-mono overflow-x-auto space-y-2">
                {msg.evidence.map((ev) => (
                  <div key={ev.tool}>
                    <div className="text-emerald-400 font-semibold">{ev.tool}()</div>
                    <pre className="text-zinc-300 whitespace-pre-wrap break-all">
                      {JSON.stringify(ev.result)}
                    </pre>
                  </div>
                ))}
              </div>
            )}
          </div>
        ))}

        {loading && (
          <div className="flex items-center gap-2 text-xs text-stone-500">
            <span className="w-2 h-2 rounded-full bg-brand-500 animate-pulse" />
            Checking live order &amp; GPS tools...
          </div>
        )}
      </div>

      <form
        onSubmit={(e) => {
          e.preventDefault();
          ask(question);
        }}
        className="p-3 border-t border-stone-100 flex items-center gap-2 bg-stone-50/50"
      >
        <input
          value={question}
          onChange={(e) => setQuestion(e.target.value)}
          placeholder="Ask about your order..."
          className="flex-1 bg-white border border-stone-200 rounded-xl px-3.5 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500/30 focus:border-brand-500"
        />
        <button
          type="submit"
          disabled={loading || !question.trim()}
          className="w-9 h-9 rounded-xl bg-brand-600 hover:bg-brand-700 disabled:opacity-40 text-white flex items-center justify-center transition-colors"
        >
          <Send className="w-4 h-4" />
        </button>
      </form>
    </div>
  );
}
