import React, { useEffect, useState } from 'react';
import { X, Check } from 'lucide-react';
import { formatCurrency } from '../api/client';
import { getDishAddOns, getDishImage, handleImgError, isLikelyVeg } from '../utils/media';

export function DishCustomizeModal({ open, item, onClose, onConfirm }) {
  const [selectedAddOns, setSelectedAddOns] = useState([]);
  const [note, setNote] = useState('');

  useEffect(() => {
    if (open) {
      setSelectedAddOns([]);
      setNote('');
    }
  }, [open, item?.id]);

  if (!open || !item) return null;

  const options = getDishAddOns(item);
  const veg = isLikelyVeg(item);
  const extraPrice = selectedAddOns.reduce((s, a) => s + Number(a.price || 0), 0);

  function toggleOption(opt) {
    setSelectedAddOns((prev) =>
      prev.some((a) => a.id === opt.id)
        ? prev.filter((a) => a.id !== opt.id)
        : [...prev, opt]
    );
  }

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/55 backdrop-blur-sm animate-fade-in">
      <div className="w-full max-w-md bg-white rounded-[2rem] shadow-2xl overflow-hidden animate-scale-in">
        <div className="relative h-44 bg-stone-200">
          <img
            src={getDishImage(item)}
            alt={item.name}
            onError={handleImgError}
            className="w-full h-full object-cover"
          />
          <div className="absolute inset-0 bg-gradient-to-t from-black/65 via-transparent to-transparent" />
          <button
            onClick={onClose}
            className="absolute top-3 right-3 p-2 rounded-full bg-white/90 text-ink hover:bg-white shadow-md"
          >
            <X className="w-4 h-4" />
          </button>
          <div className="absolute bottom-3 left-5 right-5 text-white">
            <div className="inline-flex items-center gap-1.5 text-[10px] font-bold uppercase tracking-wider bg-black/45 backdrop-blur-sm px-2 py-0.5 rounded-full">
              <span className={`w-2 h-2 rounded-full ${veg ? 'bg-emerald-400' : 'bg-red-400'}`} />
              {veg ? 'Vegetarian' : 'Non-Vegetarian'}
            </div>
            <h3 className="text-xl font-extrabold mt-1 leading-tight">{item.name}</h3>
          </div>
        </div>

        <div className="p-5 space-y-5">
          <p className="text-xs text-stone-500 leading-relaxed">{item.description}</p>

          <div className="space-y-2.5">
            <div className="text-xs font-extrabold uppercase tracking-wider text-stone-500">
              Optional Add-ons &amp; Preferences
            </div>
            <div className="space-y-2">
              {options.map((opt) => {
                const checked = selectedAddOns.some((a) => a.id === opt.id);
                return (
                  <button
                    key={opt.id}
                    type="button"
                    onClick={() => toggleOption(opt)}
                    className={`w-full flex items-center justify-between px-3.5 py-2.5 rounded-xl border text-xs font-semibold transition-all ${
                      checked
                        ? 'bg-brand-50 border-brand-500 text-brand-800'
                        : 'bg-white border-stone-200 text-ink hover:border-stone-300'
                    }`}
                  >
                    <span className="flex items-center gap-2.5">
                      <span
                        className={`w-4 h-4 rounded-md border flex items-center justify-center ${
                          checked
                            ? 'bg-brand-600 border-brand-600 text-white'
                            : 'border-stone-300'
                        }`}
                      >
                        {checked && <Check className="w-3 h-3 stroke-[3]" />}
                      </span>
                      {opt.label}
                    </span>
                    <span className="font-mono text-stone-500">
                      {opt.price > 0 ? `+${formatCurrency(opt.price)}` : 'Free'}
                    </span>
                  </button>
                );
              })}
            </div>
          </div>

          <div>
            <label className="block text-xs font-bold text-stone-600 mb-1.5">
              Cooking Instructions (optional)
            </label>
            <input
              value={note}
              onChange={(e) => setNote(e.target.value)}
              placeholder="e.g., Less oil, ring bell once"
              className="w-full rounded-xl border border-stone-200 px-3.5 py-2 text-xs focus:outline-none focus:ring-2 focus:ring-brand-500/30 focus:border-brand-500"
            />
          </div>
        </div>

        <div className="px-5 py-4 bg-stone-50 border-t border-stone-100 space-y-1.5">
          <button
            type="button"
            onClick={() => {
              onConfirm({ addOns: selectedAddOns, note: note.trim() });
              onClose();
            }}
            className="w-full py-3 rounded-2xl bg-brand-600 hover:bg-brand-700 text-white text-sm font-extrabold transition-all active:scale-95"
          >
            Add Item • {formatCurrency(Number(item.price) + extraPrice)}
          </button>
          {extraPrice > 0 && (
            <p className="text-[10px] text-center text-stone-400">
              Preference display only — backend bills base menu price ({formatCurrency(item.price)}).
            </p>
          )}
        </div>
      </div>
    </div>
  );
}
