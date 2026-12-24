import React from 'react';
import { useNavigate } from 'react-router-dom';
import {
  ShoppingBag,
  UtensilsCrossed,
  Bike,
  Shield,
  ArrowUpRight,
  ArrowRight,
  Sparkles,
  Radio,
  ShieldCheck,
  Flame,
} from 'lucide-react';
import { FOOD_IMAGES, handleImgError } from '../utils/media';

const PORTALS = [
  {
    to: '/customer',
    eyebrow: 'Consumer App',
    title: 'Customer',
    desc: 'Discover kitchens, build your cart, pay securely, and track your rider live on the map.',
    icon: ShoppingBag,
    dot: 'bg-brand-500',
    iconBg: 'bg-brand-600 text-white',
    cta: 'Open Customer App',
    ctaClass: 'bg-ink hover:bg-brand-600 text-white',
  },
  {
    to: '/restaurant',
    eyebrow: 'Partner Console',
    title: 'Kitchen Display',
    desc: 'Live 3-column order queue, menu publishing, and one-tap dispatch trigger when dishes are ready.',
    icon: UtensilsCrossed,
    dot: 'bg-amber-500',
    iconBg: 'bg-amber-500 text-zinc-950',
    cta: 'Open Kitchen KDS',
    ctaClass: 'bg-ink hover:bg-amber-500 hover:text-zinc-950 text-white',
  },
  {
    to: '/rider',
    eyebrow: 'Delivery Partner',
    title: 'Rider Fleet',
    desc: 'Toggle availability, stream live GPS coordinates every 5 seconds, accept offers, and deliver.',
    icon: Bike,
    dot: 'bg-emerald-500',
    iconBg: 'bg-emerald-600 text-white',
    cta: 'Open Rider App',
    ctaClass: 'bg-ink hover:bg-emerald-600 text-white',
  },
  {
    to: '/admin',
    eyebrow: 'Internal Console',
    title: 'Ops Command',
    desc: 'Real-time health, Redis GEO fleet density, outbox backlog, SSE streams, and SLA delay triage.',
    icon: Shield,
    dot: 'bg-sky-500',
    iconBg: 'bg-sky-500 text-slate-950',
    cta: 'Open Ops Console',
    ctaClass: 'bg-slate-900 hover:bg-sky-500 hover:text-slate-950 text-white',
  },
];

export function LandingPage() {
  const navigate = useNavigate();

  return (
    <div className="min-h-screen bg-[#f8f7f4] text-ink">
      {/* Full-bleed dark editorial hero */}
      <section className="relative bg-[#0f0e0d] text-white overflow-hidden">
        <img
          src={FOOD_IMAGES.hero}
          alt="Gourmet Indian feast"
          onError={handleImgError}
          className="absolute inset-0 w-full h-full object-cover opacity-35 scale-105"
        />
        <div className="absolute inset-0 bg-gradient-to-t from-[#0f0e0d] via-[#0f0e0d]/70 to-[#0f0e0d]/55" />
        <div className="absolute inset-0 bg-gradient-to-r from-[#0f0e0d]/95 via-[#0f0e0d]/60 to-transparent" />

        <div className="relative z-10 max-w-6xl mx-auto px-6 sm:px-10 pt-8 pb-20 sm:pb-24">
          <header className="flex items-center justify-between">
            <div className="flex items-center gap-2.5">
              <div className="w-9 h-9 rounded-xl bg-brand-600 text-white flex items-center justify-center shadow-lg shadow-brand-600/30">
                <Flame className="w-5 h-5" />
              </div>
              <span className="font-extrabold text-xl tracking-tight">
                tomato<span className="text-brand-500">.live</span>
              </span>
            </div>

            <div className="inline-flex items-center gap-2 px-3.5 py-1.5 rounded-full bg-white/10 backdrop-blur-md border border-white/15 text-xs font-medium text-emerald-300">
              <span className="relative flex h-2 w-2">
                <span className="animate-ping absolute inline-flex h-full w-full rounded-full bg-emerald-400 opacity-75" />
                <span className="relative inline-flex rounded-full h-2 w-2 bg-emerald-400" />
              </span>
              Platform Operational
            </div>
          </header>

          <div className="mt-16 sm:mt-20 max-w-2xl space-y-6 animate-fade-up">
            <p className="text-xs font-bold uppercase tracking-[0.2em] text-brand-400">
              Real-Time Food Delivery Platform
            </p>
            <h1 className="text-4xl sm:text-6xl font-extrabold tracking-tight leading-[1.04]">
              Hot food, delivered with <span className="text-brand-500">live precision.</span>
            </h1>
            <p className="text-stone-300 text-base sm:text-lg leading-relaxed max-w-xl">
              Four purpose-built portals powered by a single real-time dispatch engine — crafted for
              customers, kitchens, riders, and operations teams.
            </p>

            <div className="pt-2 flex flex-wrap items-center gap-3">
              <button
                onClick={() => navigate('/customer')}
                className="inline-flex items-center gap-2 px-6 py-3.5 rounded-2xl bg-brand-600 hover:bg-brand-500 text-white text-sm font-bold shadow-xl shadow-brand-600/25 transition-all hover:-translate-y-0.5 active:scale-95"
              >
                Order Food Now
                <ArrowRight className="w-4 h-4" />
              </button>
              <a
                href="#portals"
                className="inline-flex items-center gap-2 px-5 py-3.5 rounded-2xl bg-white/10 hover:bg-white/15 border border-white/15 text-white text-sm font-semibold backdrop-blur-md transition-colors"
              >
                Explore All 4 Portals
              </a>
            </div>
          </div>

          <div className="mt-14 pt-8 border-t border-white/10 grid grid-cols-1 sm:grid-cols-3 gap-6 text-xs text-stone-300">
            <div className="flex items-center gap-3">
              <div className="w-8 h-8 rounded-lg bg-white/10 flex items-center justify-center shrink-0">
                <ShieldCheck className="w-4 h-4 text-emerald-400" />
              </div>
              <div>
                <div className="font-bold text-white">Atomic Dispatch</div>
                <div className="text-stone-400">Zero double-assignments or capacity breaches</div>
              </div>
            </div>
            <div className="flex items-center gap-3">
              <div className="w-8 h-8 rounded-lg bg-white/10 flex items-center justify-center shrink-0">
                <Radio className="w-4 h-4 text-sky-400" />
              </div>
              <div>
                <div className="font-bold text-white">5s Live GPS &amp; SSE</div>
                <div className="text-stone-400">Redis GEO tracking with honest ETA</div>
              </div>
            </div>
            <div className="flex items-center gap-3">
              <div className="w-8 h-8 rounded-lg bg-white/10 flex items-center justify-center shrink-0">
                <Sparkles className="w-4 h-4 text-amber-400" />
              </div>
              <div>
                <div className="font-bold text-white">Grounded AI Support</div>
                <div className="text-stone-400">Verified against 5 read-only DB tools</div>
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* Clean, focused 4-portal directory */}
      <section id="portals" className="max-w-6xl mx-auto px-6 sm:px-10 py-16 sm:py-20 space-y-8">
        <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-3">
          <div>
            <p className="text-xs font-bold uppercase tracking-[0.18em] text-brand-600">Workspaces</p>
            <h2 className="text-3xl font-extrabold tracking-tight text-ink mt-1">
              Dedicated portals for every role
            </h2>
          </div>
          <p className="text-sm text-stone-500 max-w-sm">
            Each workspace opens independently with its own layout, branding, and controls.
          </p>
        </div>

        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-5">
          {PORTALS.map((p, idx) => {
            const Icon = p.icon;
            return (
              <div
                key={p.to}
                onClick={() => navigate(p.to)}
                className={`animate-fade-up delay-${(idx + 1) * 75} group cursor-pointer card-editorial rounded-3xl p-6 flex flex-col justify-between transition-all duration-300 hover:-translate-y-1`}
              >
                <div className="space-y-4">
                  <div className="flex items-center justify-between">
                    <div
                      className={`w-11 h-11 rounded-2xl flex items-center justify-center shadow-sm group-hover:scale-105 transition-transform ${p.iconBg}`}
                    >
                      <Icon className="w-5 h-5" />
                    </div>
                    <span className="inline-flex items-center gap-1.5 text-[11px] font-semibold text-stone-500">
                      <span className={`w-1.5 h-1.5 rounded-full ${p.dot}`} />
                      {p.eyebrow}
                    </span>
                  </div>

                  <div>
                    <h3 className="text-xl font-extrabold tracking-tight text-ink">{p.title}</h3>
                    <p className="text-sm text-stone-500 mt-1.5 leading-relaxed">{p.desc}</p>
                  </div>
                </div>

                <button
                  type="button"
                  onClick={(e) => {
                    e.stopPropagation();
                    navigate(p.to);
                  }}
                  className={`mt-6 w-full inline-flex items-center justify-center gap-1.5 py-2.5 rounded-xl text-xs font-bold transition-all active:scale-95 ${p.ctaClass}`}
                >
                  {p.cta}
                  <ArrowUpRight className="w-3.5 h-3.5" />
                </button>
              </div>
            );
          })}
        </div>
      </section>

      <footer className="border-t border-stone-200/80 py-6">
        <div className="max-w-6xl mx-auto px-6 sm:px-10 flex flex-wrap items-center justify-between gap-3 text-xs text-stone-500">
          <div className="flex items-center gap-2 font-semibold text-ink">
            <Flame className="w-3.5 h-3.5 text-brand-600" />
            tomato.live
          </div>
          <div>Spring Boot 3 • MySQL • Redis GEO • RabbitMQ • React + Tailwind</div>
        </div>
      </footer>
    </div>
  );
}
