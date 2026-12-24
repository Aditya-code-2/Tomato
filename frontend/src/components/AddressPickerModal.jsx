import React, { useEffect, useState } from 'react';
import { X, MapPin, Navigation, LocateFixed } from 'lucide-react';
import { LiveMap } from './LiveMap';

const PRESET_AREAS = [
  { label: 'Connaught Place', address: 'Block B, Connaught Place, New Delhi', lat: 28.6315, lng: 77.2167 },
  { label: 'India Gate', address: 'Central Secretariat, New Delhi', lat: 28.6139, lng: 77.209 },
  { label: 'Karol Bagh', address: 'Ajmal Khan Road, Karol Bagh, Delhi', lat: 28.6519, lng: 77.1909 },
  { label: 'Hauz Khas', address: 'Hauz Khas Village, South Delhi', lat: 28.5494, lng: 77.2001 },
  { label: 'Saket', address: 'Select Citywalk, Saket, New Delhi', lat: 28.5284, lng: 77.219 },
];

export function AddressPickerModal({ open, value, onClose, onSave }) {
  const [draft, setDraft] = useState(
    value || { label: 'Connaught Place', address: 'Connaught Place, New Delhi', lat: 28.6249, lng: 77.218 }
  );
  const [locating, setLocating] = useState(false);
  const [geoError, setGeoError] = useState('');

  function detectMyLocation() {
    if (!navigator.geolocation) {
      setGeoError('Browser geolocation is not supported on this device.');
      return;
    }
    setLocating(true);
    setGeoError('');
    navigator.geolocation.getCurrentPosition(
      (pos) => {
        setDraft((prev) => ({
          ...prev,
          label: 'Current Location',
          address: prev.address || 'Detected GPS location',
          lat: Number(pos.coords.latitude.toFixed(6)),
          lng: Number(pos.coords.longitude.toFixed(6)),
        }));
        setLocating(false);
      },
      (err) => {
        setGeoError(
          err.code === 1
            ? 'Location permission denied. Click on the map to pin manually.'
            : 'Could not detect GPS location. Try clicking on the map.'
        );
        setLocating(false);
      },
      { enableHighAccuracy: true, timeout: 8000 }
    );
  }

  useEffect(() => {
    if (open && value) setDraft(value);
  }, [open, value]);

  useEffect(() => {
    if (!open) return;
    const onKey = (e) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [open, onClose]);

  if (!open) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/55 backdrop-blur-sm animate-fade-in">
      <div className="w-full max-w-2xl bg-white rounded-[2rem] shadow-2xl overflow-hidden animate-scale-in">
        <div className="px-6 py-4 border-b border-stone-100 flex items-center justify-between">
          <div>
            <h2 className="text-lg font-extrabold text-ink flex items-center gap-2">
              <MapPin className="w-5 h-5 text-brand-600" />
              Select Delivery Location
            </h2>
            <p className="text-xs text-stone-500 mt-0.5">
              Click anywhere on the map or drag the red pin to set your exact drop point.
            </p>
          </div>
          <button onClick={onClose} className="p-2 rounded-xl hover:bg-stone-100 text-stone-500">
            <X className="w-5 h-5" />
          </button>
        </div>

        <div className="p-5 space-y-4">
          <div className="flex gap-2 overflow-x-auto no-scrollbar">
            <button
              type="button"
              onClick={detectMyLocation}
              disabled={locating}
              className="inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-full text-xs font-extrabold whitespace-nowrap border bg-emerald-50 hover:bg-emerald-100 text-emerald-800 border-emerald-200 transition-all disabled:opacity-60"
            >
              <LocateFixed className={`w-3.5 h-3.5 ${locating ? 'animate-spin' : ''}`} />
              {locating ? 'Detecting…' : 'Use My GPS'}
            </button>
            {PRESET_AREAS.map((area) => {
              const active = Math.abs(draft.lat - area.lat) < 0.002 && Math.abs(draft.lng - area.lng) < 0.002;
              return (
                <button
                  key={area.label}
                  type="button"
                  onClick={() => setDraft({ ...area })}
                  className={`inline-flex items-center gap-1.5 px-3.5 py-1.5 rounded-full text-xs font-bold whitespace-nowrap border transition-all ${
                    active
                      ? 'bg-brand-600 text-white border-brand-600'
                      : 'bg-stone-50 hover:bg-brand-50 text-ink border-stone-200'
                  }`}
                >
                  <Navigation className="w-3 h-3" />
                  {area.label}
                </button>
              );
            })}
          </div>

          {geoError && (
            <div className="rounded-xl bg-amber-50 border border-amber-200 px-3 py-2 text-xs font-medium text-amber-900">
              {geoError}
            </div>
          )}

          <LiveMap
            selectable
            selectedLocation={{ lat: draft.lat, lng: draft.lng }}
            onSelectLocation={({ lat, lng }) =>
              setDraft((prev) => ({
                ...prev,
                label: 'Pinned Location',
                lat,
                lng,
              }))
            }
            height="310px"
            showControls={false}
          />

          <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <div className="sm:col-span-2">
              <label className="block text-[11px] font-bold uppercase tracking-wider text-stone-500 mb-1">
                Complete Delivery Address
              </label>
              <input
                value={draft.address}
                onChange={(e) => setDraft({ ...draft, address: e.target.value })}
                className="w-full rounded-xl border border-stone-200 px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500/30 focus:border-brand-500"
                placeholder="Flat, building, landmark…"
              />
            </div>
            <div>
              <label className="block text-[11px] font-bold uppercase tracking-wider text-stone-500 mb-1">
                Pinned Coords
              </label>
              <div className="rounded-xl bg-stone-50 border border-stone-200 px-3 py-2.5 text-xs font-mono tabular text-stone-600">
                {draft.lat.toFixed(4)}, {draft.lng.toFixed(4)}
              </div>
            </div>
          </div>
        </div>

        <div className="px-6 py-4 bg-stone-50 border-t border-stone-100 flex items-center justify-end gap-2.5">
          <button
            type="button"
            onClick={onClose}
            className="px-4 py-2.5 rounded-xl text-xs font-bold text-stone-600 hover:bg-stone-200 transition-colors"
          >
            Cancel
          </button>
          <button
            type="button"
            onClick={() => {
              onSave(draft);
              onClose();
            }}
            className="px-6 py-2.5 rounded-xl bg-brand-600 hover:bg-brand-700 text-white text-xs font-extrabold transition-all active:scale-95"
          >
            Confirm Location
          </button>
        </div>
      </div>
    </div>
  );
}
