import React from 'react';
import { AlertTriangle, RotateCcw, Home } from 'lucide-react';

export class ErrorBoundary extends React.Component {
  constructor(props) {
    super(props);
    this.state = { hasError: false, message: '' };
  }

  static getDerivedStateFromError(error) {
    return { hasError: true, message: error?.message || 'Unexpected UI error occurred.' };
  }

  componentDidCatch(error, info) {
    // Keep structured log for production telemetry integrations
    console.error('[TomatoErrorBoundary]', error, info);
  }

  render() {
    if (this.state.hasError) {
      return (
        <div className="min-h-screen bg-[#f8f7f4] flex items-center justify-center p-6">
          <div className="max-w-md w-full bg-white rounded-3xl border border-stone-200 shadow-float p-8 text-center space-y-5">
            <div className="w-14 h-14 rounded-2xl bg-brand-50 text-brand-600 flex items-center justify-center mx-auto">
              <AlertTriangle className="w-7 h-7" />
            </div>
            <div>
              <h1 className="text-xl font-extrabold text-ink">Something went wrong</h1>
              <p className="text-sm text-stone-500 mt-1.5 leading-relaxed">
                {this.state.message}
              </p>
            </div>
            <div className="flex items-center justify-center gap-3 pt-1">
              <button
                onClick={() => window.location.reload()}
                className="inline-flex items-center gap-1.5 px-5 py-2.5 rounded-xl bg-brand-600 hover:bg-brand-700 text-white text-xs font-bold transition-colors"
              >
                <RotateCcw className="w-3.5 h-3.5" /> Reload Page
              </button>
              <a
                href="/"
                className="inline-flex items-center gap-1.5 px-5 py-2.5 rounded-xl bg-stone-100 hover:bg-stone-200 text-ink text-xs font-bold transition-colors"
              >
                <Home className="w-3.5 h-3.5" /> Portal Hub
              </a>
            </div>
          </div>
        </div>
      );
    }
    return this.props.children;
  }
}
