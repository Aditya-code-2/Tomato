import React, { useEffect, useRef, useState } from 'react';
import { Sparkles, Send, ShieldCheck, ChevronDown, ChevronUp, Copy, Check } from 'lucide-react';
import { api, formatOrderCode, getApiError } from '../api/client';
import { StatusBadge } from './StatusBadge';

const QUICK_PROMPTS = [
  'Where is my order?',
  'When will it arrive?',
  'Why is my order late?',
  'Payment & bill status',
  'Can I cancel?',
];

export function SupportChat({ orderId }) {
  const [question, setQuestion] = useState('');
  const [conversationId, setConversationId] = useState(null);
  const [messages, setMessages] = useState([]);
  const [loading, setLoading] = useState(false);
  const [openEvidenceIdx, setOpenEvidenceIdx] = useState(null);
  const [copied, setCopied] = useState(false);
  const bottomRef = useRef(null);

  const orderCode = orderId ? formatOrderCode(orderId) : null;

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages, loading]);

  function copyCode() {
    if (!orderCode) return;
    navigator.clipboard?.writeText(orderCode).catch(() => {});
    setCopied(true);
    setTimeout(() => setCopied(false), 1500);
  }

  async function ask(text) {
    const trimmed = text.trim();
    if (!trimmed || loading) return;
    const nowTime = new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' });
    setMessages((m) => [...m, { role: 'USER', text: trimmed, time: nowTime }]);
    setQuestion('');
    setLoading(true);
    try {
      // Friendly local reply when no order exists yet (even on older backend JARs)
      if (!orderId) {
        const lower = trimmed.toLowerCase();
        let reply =
          "You don't have an active order yet. Browse our Connaught Place kitchens, add dishes, and place an order — I'll track live status, rider GPS, ETA, and delays right here!";
        if (lower.includes('coupon') || lower.includes('promo') || lower.includes('offer')) {
          reply = 'You can apply TOMATO50 (₹50 off above ₹249) or SAVE10 (10% off up to ₹75) in your cart checkout drawer. Delivery is FREE above ₹199!';
        } else if (lower.includes('cancel')) {
          reply = 'You can cancel an order directly from your live tracking card while its status is PLACED.';
        }
        setMessages((m) => [
          ...m,
          { role: 'ASSISTANT', text: reply, delayCategory: 'NONE', evidence: [], time: nowTime },
        ]);
        return;
      }

      const { data } = await api.post('/api/support/ask', {
        order_id: orderId,
        conversation_id: conversationId || undefined,
        question: trimmed,
      });
      setConversationId(data.conversation_id);
      // Replace any raw 36-char UUID echoed by an older backend binary with crisp short #TMT-XXXXXX code!
      const cleanAnswer = String(data.answer || '').replace(
        /\b[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\b/gi,
        (match) => formatOrderCode(match)
      );
      setMessages((m) => [
        ...m,
        {
          role: 'ASSISTANT',
          text: cleanAnswer,
          delayCategory: data.delay_category,
          provider: data.provider,
          evidence: data.tool_evidence || [],
          time: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
        },
      ]);
    } catch (err) {
      setMessages((m) => [
        ...m,
        {
          role: 'ASSISTANT',
          text: getApiError(err, 'Support is temporarily unavailable. Please sign in and try again.'),
          isError: true,
          time: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
        },
      ]);
    } finally {
      setLoading(false);
    }
  }

  return (
    <div className="flex flex-col h-full bg-white rounded-3xl border border-stone-200/80 shadow-float overflow-hidden">
      <div className="px-4 py-3.5 border-b border-stone-100 flex items-center justify-between gap-2 bg-gradient-to-r from-brand-50/70 to-white">
        <div className="flex items-center gap-2.5 min-w-0">
          <div className="w-8 h-8 rounded-xl bg-brand-600 text-white flex items-center justify-center shrink-0">
            <Sparkles className="w-4 h-4" />
          </div>
          <div className="min-w-0">
            <h3 className="text-sm font-extrabold text-ink leading-none">Tomato Concierge</h3>
            <p className="text-[11px] text-stone-500 mt-1 flex items-center gap-1">
              <ShieldCheck className="w-3 h-3 text-emerald-600 shrink-0" />
              Live DB grounded
            </p>
          </div>
        </div>

        {orderCode && (
          <button
            type="button"
            onClick={copyCode}
            title="Copy order code"
            className="inline-flex items-center gap-1 px-2.5 py-1 rounded-lg bg-white border border-stone-200 text-[11px] font-mono font-bold text-ink hover:border-brand-300 shrink-0"
          >
            #{orderCode}
            {copied ? <Check className="w-3 h-3 text-emerald-600" /> : <Copy className="w-3 h-3 text-stone-400" />}
          </button>
        )}
      </div>

      <div className="flex-1 overflow-y-auto px-4 py-4 space-y-3 min-h-[220px]">
        {messages.length === 0 && (
          <div className="space-y-3">
            <p className="text-xs text-stone-500 leading-relaxed">
              {orderCode
                ? `Ask anything about order #${orderCode} — live status, rider tracking, ETA, delays, payment, or cancellation.`
                : 'Ask about orders, delivery fees, coupons, or how cancellation works.'}
            </p>
            <div className="flex flex-wrap gap-1.5">
              {QUICK_PROMPTS.map((prompt) => (
                <button
                  key={prompt}
                  onClick={() => ask(prompt)}
                  className="text-[11px] font-semibold px-3 py-1.5 rounded-full bg-stone-50 hover:bg-brand-50 hover:text-brand-700 border border-stone-200 hover:border-brand-200 text-stone-700 transition-colors"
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
              className={`max-w-[90%] rounded-2xl px-3.5 py-2.5 text-xs sm:text-sm leading-relaxed ${
                msg.role === 'USER'
                  ? 'bg-ink text-white rounded-br-md'
                  : msg.isError
                    ? 'bg-brand-50 text-brand-700 border border-brand-200 rounded-bl-md'
                    : 'bg-stone-50 text-ink border border-stone-200/80 rounded-bl-md'
              }`}
            >
              {msg.text}
            </div>

            <div className="mt-1 flex items-center gap-2 flex-wrap px-1">
              {msg.time && <span className="text-[10px] text-stone-400">{msg.time}</span>}
              {msg.role === 'ASSISTANT' && !msg.isError && msg.delayCategory && msg.delayCategory !== 'NONE' && (
                <StatusBadge value={msg.delayCategory} />
              )}
              {msg.role === 'ASSISTANT' && !msg.isError && msg.evidence?.length > 0 && (
                <button
                  onClick={() => setOpenEvidenceIdx(openEvidenceIdx === idx ? null : idx)}
                  className="inline-flex items-center gap-0.5 text-[10px] font-semibold text-stone-500 hover:text-ink"
                >
                  {msg.evidence.length} live checks
                  {openEvidenceIdx === idx ? <ChevronUp className="w-3 h-3" /> : <ChevronDown className="w-3 h-3" />}
                </button>
              )}
            </div>

            {openEvidenceIdx === idx && msg.evidence && (
              <div className="mt-1.5 w-full rounded-xl bg-zinc-950 text-zinc-200 p-3 text-[10px] font-mono overflow-x-auto space-y-2">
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
            Checking live order &amp; GPS…
          </div>
        )}
        <div ref={bottomRef} />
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
          placeholder="Ask about your order…"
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
