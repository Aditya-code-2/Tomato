import React from 'react';

const STATUS_MAP = {
  PLACED: 'bg-amber-50 text-amber-800 border-amber-200/80',
  ACCEPTED: 'bg-sky-50 text-sky-800 border-sky-200/80',
  READY: 'bg-violet-50 text-violet-800 border-violet-200/80',
  PICKED_UP: 'bg-indigo-50 text-indigo-800 border-indigo-200/80',
  DELIVERED: 'bg-emerald-50 text-emerald-800 border-emerald-200/80',
  CANCELLED: 'bg-stone-100 text-stone-600 border-stone-200',
  PENDING: 'bg-amber-50 text-amber-800 border-amber-200/80',
  SUCCEEDED: 'bg-emerald-50 text-emerald-800 border-emerald-200/80',
  FAILED: 'bg-brand-50 text-brand-700 border-brand-200',
  REFUNDED: 'bg-stone-100 text-stone-600 border-stone-200',
  NONE: 'bg-emerald-50 text-emerald-700 border-emerald-200/80',
  RESTAURANT: 'bg-orange-50 text-orange-800 border-orange-200',
  RIDER_UNAVAILABLE: 'bg-rose-50 text-rose-800 border-rose-200',
  TRAFFIC: 'bg-amber-50 text-amber-800 border-amber-200',
  PAYMENT: 'bg-red-50 text-red-800 border-red-200',
  TECHNICAL: 'bg-slate-100 text-slate-800 border-slate-300',
  ONLINE: 'bg-emerald-50 text-emerald-700 border-emerald-200',
  OFFLINE: 'bg-stone-100 text-stone-600 border-stone-200',
};

const LABELS = {
  PICKED_UP: 'Picked Up',
  RIDER_UNAVAILABLE: 'No Rider Nearby',
};

export function StatusBadge({ value, className = '' }) {
  const key = String(value || 'UNKNOWN').toUpperCase();
  const style = STATUS_MAP[key] || 'bg-stone-100 text-stone-700 border-stone-200';
  const label = LABELS[key] || key.replace(/_/g, ' ').replace(/\b\w/g, (c) => c.toUpperCase());

  return (
    <span
      className={`inline-flex items-center px-2.5 py-0.5 rounded-full text-xs font-semibold border tracking-tight ${style} ${className}`}
    >
      {label}
    </span>
  );
}
