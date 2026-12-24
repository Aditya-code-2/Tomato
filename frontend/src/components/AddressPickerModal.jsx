import React, { useEffect, useState } from 'react';
import { X, MapPin, Navigation, LocateFixed, Search, CheckCircle2 } from 'lucide-react';
import { LiveMap } from './LiveMap';
import { reverseGeocode, searchLocations } from '../utils/geocoding';

const PRESET_AREAS = [
  { label: 'Connaught Place', address: 'Block B, Connaught Place, New Delhi', lat: 28.6315, lng: 77.2167 },
  { label: 'India Gate', address: 'Central Secretariat, New Delhi', lat: 28.6139, lng: 77.209 },
  { label: 'Karol Bagh', address: 'Ajmal Khan Road, Karol Bagh, Delhi', lat: 28.6519, lng: 77.1909 },
  { label: 'Hauz Khas', address: 'Hauz Khas Village, South Delhi', lat: 28.5494, lng: 77.2001 },
  { label: 'Saket', address: 'Select Citywalk, Saket, New Delhi', lat: 28.5284, lng: 77.219 },
];

export function AddressPickerModal({ open, value, onClose, onSave, title = 'Select Location' }) {
  const [draft, setDraft] = useState(
    value || PRESET_AREAS[0]
  );
  const [query, setQuery] = useState('');
  const [results, setResults] = useState([]);
  const [searching, setSearching] = useState(false);
  const [locating, setLocating] = useState(false);
  const [resolving, setResolving] = useState(false);
  const [geoError, setGeoError] = useState('');

  useEffect(() => {
    if (open && value) {
      setDraft(value);
      setQuery('');
      setResults([]);
      setGeoError('');
    }
  }, [open, value]);

  // Debounced free Nominatim location search
  useEffect(() => {
    if (!open || query.trim().length < 3) {
      setResults([]);
      return;
    }
    const controller = new AbortController();
    const timer = setTimeout(async () => {
      setSearching(true);
      try {
        const list = await searchLocations(query, controller.signal);
        setResults(list);
      } catch {
        setResults([]);
      } finally {
        setSearching(false);
      }
    }, 350);
    return () => {
      clearTimeout(timer);
      controller.abort();
    };
  }, [query, open]);

  useEffect(() => {
    if (!open) return;
    const onKey = (e) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [open, onClose]);

  async function applyCoordinates(lat, lng, fallbackLabel = 'Pinned Location') {
    setDraft((prev) => ({ ...prev, lat, lng, label: fallbackLabel }));
    setResolving(true);
    const resolved = await reverseGeocode(lat, lng);
    setResolving(false);
    if (resolved) {
      setDraft((prev) => ({
        ...prev,
        label: resolved.label,
        address: resolved.address,
        lat,
        lng,
      }));
    }
  }

  function detectMyLocation() {
    if (!navigator.geolocation) {
      setGeoError('Browser location is not supported on this device.');
      return;
    }
    setLocating(true);
    setGeoError('');
    navigator.geolocation.getCurrentPosition(
      async (pos) => {
        const realLat = Number(pos.coords.latitude.toFixed(6));
        const realLng = Number(pos.coords.longitude.toFixed(6));
        await applyCoordinates(realLat, realLng, 'Current Location');
        setLocating(false);
      },
      (err) => {
        setGeoError(
          err.code === 1
            ? 'Location permission denied. Search your area or drag the pin on the map.'
            : 'Could not detect current location. Search your area or drag the pin.'
        );
        setLocating(false);
      },
      { enableHighAccuracy: true, timeout: 8000 }
    );
  }

  if (!open) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/55 backdrop-blur-sm animate-fade-in">
      <div className="w-full max-w-2xl bg-white rounded-[2rem] shadow-2xl overflow-hidden animate-scale-in">
        <div className="px-6 py-4 border-b border-stone-100 flex items-center justify-between">
          <div>
            <h2 className="text-lg font-extrabold text-ink flex items-center gap-2">
              <MapPin className="w-5 h-5 text-brand-600" />
              {title}
            </h2>
            <p className="text-xs text-stone-500 mt-0.5">
              Search any area, use your GPS, or drag the red pin on the map.
            </p>
          </div>
          <button onClick={onClose} className="p-2 rounded-xl hover:bg-stone-100 text-stone-500">
            <X className="w-5 h-5" />
          </button>
        </div>

        <div className="p-5 space-y-4">
          {/* Live Address Search Box */}
          <div className="relative">
            <Search className="w-4 h-4 text-stone-400 absolute left-3.5 top-1/2 -translate-y-1/2" />
            <input
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Search area, street, landmark, or city (e.g., Lajpat Nagar)…"
              className="w-full pl-10 pr-4 py-2.5 rounded-xl border border-stone-200 bg-stone-50/60 focus:bg-white text-sm focus:outline-none focus:ring-2 focus:ring-brand-500/30 focus:border-brand-500"
            />
            {searching && (
              <span className="absolute right-3.5 top-1/2 -translate-y-1/2 text-[11px] font-semibold text-stone-400">
                Searching…
              </span>
            )}
            {results.length > 0 && (
              <div className="absolute left-0 right-0 top-[calc(100%+6px)] bg-white rounded-2xl border border-stone-200 shadow-2xl overflow-hidden z-[500]">
                {results.map((item) => (
                  <button
                    key={item.id}
                    type="button"
                    onClick={() => {
                      setDraft({
                        label: item.label,
                        address: item.address,
                        lat: item.lat,
                        lng: item.lng,
                      });
                      setQuery('');
                      setResults([]);
                    }}
                    className="w-full px-4 py-2.5 text-left hover:bg-brand-50 flex items-start gap-2.5 border-b border-stone-100 last:border-b-0 transition-colors"
                  >
                    <MapPin className="w-4 h-4 text-brand-600 shrink-0 mt-0.5" />
                    <div className="min-w-0">
                      <div className="text-xs font-extrabold text-ink truncate">{item.label}</div>
                      <div className="text-[11px] text-stone-500 truncate">{item.address}</div>
                    </div>
                  </button>
                ))}
              </div>
            )}
          </div>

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
            onSelectLocation={({ lat, lng }) => applyCoordinates(lat, lng)}
            height="280px"
            showControls={false}
          />

          <div className="space-y-2">
            <label className="flex items-center justify-between text-[11px] font-bold uppercase tracking-wider text-stone-500">
              <span>Full Address / Landmark</span>
              <span className="inline-flex items-center gap-1 text-emerald-700 normal-case font-semibold">
                <CheckCircle2 className="w-3.5 h-3.5" />
                {resolving ? 'Finding address…' : draft.label || 'Location selected'}
              </span>
            </label>
            <input
              value={draft.address}
              onChange={(e) => setDraft({ ...draft, address: e.target.value })}
              className="w-full rounded-xl border border-stone-200 px-3.5 py-2.5 text-sm focus:outline-none focus:ring-2 focus:ring-brand-500/30 focus:border-brand-500"
              placeholder="House/Flat no., building name, landmark…"
            />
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
