import React from 'react';
import { Check, ChefHat, PackageCheck, Bike, Home, Receipt } from 'lucide-react';

const STEPS = [
  { key: 'PLACED', label: 'Placed', icon: Receipt },
  { key: 'ACCEPTED', label: 'Preparing', icon: ChefHat },
  { key: 'READY', label: 'Ready', icon: PackageCheck },
  { key: 'PICKED_UP', label: 'On the way', icon: Bike },
  { key: 'DELIVERED', label: 'Delivered', icon: Home },
];

export function OrderStepper({ status }) {
  if (status === 'CANCELLED') {
    return (
      <div className="rounded-2xl border border-stone-200 bg-stone-50 px-4 py-3 text-sm font-medium text-stone-600">
        This order was cancelled.
      </div>
    );
  }

  const activeIdx = Math.max(0, STEPS.findIndex((s) => s.key === status));

  return (
    <div className="w-full py-2">
      <div className="flex items-center justify-between relative">
        <div className="absolute left-4 right-4 top-5 h-[2px] bg-stone-200 -z-0" />
        <div
          className="absolute left-4 top-5 h-[2px] bg-brand-600 transition-all duration-500 -z-0"
          style={{ width: `calc(${(activeIdx / (STEPS.length - 1)) * 100}% - 16px)` }}
        />

        {STEPS.map((step, idx) => {
          const Icon = step.icon;
          const done = idx < activeIdx || status === 'DELIVERED';
          const current = idx === activeIdx && status !== 'DELIVERED';
          return (
            <div key={step.key} className="relative z-10 flex flex-col items-center gap-2">
              <div
                className={`w-10 h-10 rounded-full flex items-center justify-center transition-all duration-300 border-2 ${
                  done
                    ? 'bg-brand-600 border-brand-600 text-white shadow-sm'
                    : current
                      ? 'bg-white border-brand-600 text-brand-600 ring-4 ring-brand-100'
                      : 'bg-white border-stone-200 text-stone-400'
                }`}
              >
                {done ? <Check className="w-4 h-4 stroke-[2.6]" /> : <Icon className="w-4 h-4" />}
              </div>
              <span
                className={`text-[11px] sm:text-xs font-semibold tracking-tight ${
                  done || current ? 'text-ink' : 'text-stone-400'
                }`}
              >
                {step.label}
              </span>
            </div>
          );
        })}
      </div>
    </div>
  );
}
