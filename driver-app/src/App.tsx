import { useEffect, useRef, useState } from 'react';
import {
  Truck,
  MapPin,
  Navigation,
  CheckCircle2,
  AlertTriangle,
  PackageCheck,
  Clock,
  RefreshCw,
  UserCheck,
  ShieldCheck,
} from 'lucide-react';
import {
  fetchDriverManifests,
  submitDeliveryUpdate,
  login,
} from './api/driverGateway';
import type { DriverManifest, DeliveryStatus } from './api/driverGateway';
import { LiveDeliveryMap } from './components/LiveDeliveryMap';

function SignaturePad({
  onChange,
  onClear,
}: {
  onChange: (value: string) => void;
  onClear: () => void;
}) {
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const drawingRef = useRef(false);

  const getPoint = (event: React.PointerEvent<HTMLCanvasElement>) => {
    const canvas = canvasRef.current;
    if (!canvas) return null;
    const rect = canvas.getBoundingClientRect();
    return {
      x: (event.clientX - rect.left) * (canvas.width / rect.width),
      y: (event.clientY - rect.top) * (canvas.height / rect.height),
    };
  };

  const finishStroke = (event: React.PointerEvent<HTMLCanvasElement>) => {
    if (!drawingRef.current) return;
    drawingRef.current = false;
    event.currentTarget.releasePointerCapture(event.pointerId);
    onChange(canvasRef.current?.toDataURL('image/png') || '');
  };

  const clear = () => {
    const canvas = canvasRef.current;
    if (!canvas) return;
    const context = canvas.getContext('2d');
    context?.clearRect(0, 0, canvas.width, canvas.height);
    onClear();
  };

  return (
    <div className="space-y-1.5">
      <canvas
        ref={canvasRef}
        width={300}
        height={120}
        onPointerDown={(event) => {
          const point = getPoint(event);
          if (!point) return;
          event.currentTarget.setPointerCapture(event.pointerId);
          const context = event.currentTarget.getContext('2d');
          if (!context) return;
          context.strokeStyle = '#e2e8f0';
          context.lineWidth = 2;
          context.lineCap = 'round';
          context.beginPath();
          context.moveTo(point.x, point.y);
          drawingRef.current = true;
        }}
        onPointerMove={(event) => {
          if (!drawingRef.current) return;
          const point = getPoint(event);
          if (!point) return;
          const context = event.currentTarget.getContext('2d');
          context?.lineTo(point.x, point.y);
          context?.stroke();
        }}
        onPointerUp={finishStroke}
        onPointerCancel={finishStroke}
        className="w-full h-28 bg-slate-900 border border-slate-700 rounded-lg touch-none cursor-crosshair"
      />
      <button type="button" onClick={clear} className="text-[11px] text-slate-400 hover:text-white">
        Clear signature
      </button>
    </div>
  );
}

export default function App() {
  const [manifests, setManifests] = useState<DriverManifest[]>([]);
  const [activeTab, setActiveTab] = useState<'ACTIVE' | 'COMPLETED'>('ACTIVE');
  const [podInputs, setPodInputs] = useState<Record<string, string>>({});
  const [recipientInputs, setRecipientInputs] = useState<Record<string, string>>({});
  const [updatingId, setUpdatingId] = useState<string | null>(null);
  const [gatewayConnected, setGatewayConnected] = useState<boolean>(true);
  const [authenticated, setAuthenticated] = useState<boolean>(() =>
    sessionStorage.getItem('role') === 'DRIVER' && Boolean(
      sessionStorage.getItem('token') || sessionStorage.getItem('jwt') ||
      sessionStorage.getItem('jwtToken') || sessionStorage.getItem('JWT') ||
      sessionStorage.getItem('authToken')
    )
  );
  const [loginUsername, setLoginUsername] = useState('');
  const [loginPassword, setLoginPassword] = useState('');
  const [loggingIn, setLoggingIn] = useState(false);
  const [loginError, setLoginError] = useState<string | null>(null);
  const [signatureInputs, setSignatureInputs] = useState<Record<string, string>>({});
  const [photoInputs, setPhotoInputs] = useState<Record<string, string>>({});
  const [failureReasonInputs, setFailureReasonInputs] = useState<Record<string, string>>({});

  const loadManifests = async () => {
    try {
      const data = await fetchDriverManifests();
      setManifests(data);
      setGatewayConnected(true);
    } catch {
      setGatewayConnected(false);
    }
  };

  useEffect(() => {
    if (!authenticated) return;
    const initialLoad = window.setTimeout(loadManifests, 0);
    const interval = setInterval(loadManifests, 2000);
    return () => {
      window.clearTimeout(initialLoad);
      clearInterval(interval);
    };
  }, [authenticated]);

  const handleLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!loginUsername.trim() || !loginPassword.trim()) return;
    setLoggingIn(true);
    setLoginError(null);
    try {
      const result = await login(loginUsername.trim(), loginPassword, 'DRIVER');
      ['token', 'jwt', 'jwtToken', 'JWT', 'authToken'].forEach((key) =>
        sessionStorage.setItem(key, result.token)
      );
      sessionStorage.setItem('role', result.role);
      sessionStorage.setItem('clientId', loginUsername.trim());
      setAuthenticated(result.role === 'DRIVER');
    } catch (err) {
      setLoginError(err instanceof Error ? err.message : 'Login failed');
    } finally {
      setLoggingIn(false);
    }
  };

  const handleLogout = () => {
    ['token', 'jwt', 'jwtToken', 'JWT', 'authToken', 'role', 'clientId'].forEach((key) =>
      sessionStorage.removeItem(key)
    );
    setAuthenticated(false);
    setManifests([]);
  };

  const handleStatusChange = async (orderId: string, newStatus: DeliveryStatus) => {
    setUpdatingId(orderId);
    const note = podInputs[orderId]?.trim();
    const recipient = recipientInputs[orderId]?.trim();

    let formattedPod = note || 'Status updated via SwiftDriver App';
    if (newStatus === 'DELIVERED') {
      formattedPod = `Signed by: ${recipient || 'Recipient at Gate'}${note ? ` — ${note}` : ''}`;
    } else if (newStatus === 'IN_TRANSIT') {
      formattedPod = note || 'Parcel loaded at Central Hub; vehicle en route';
    } else if (newStatus === 'FAILED_ATTEMPT') {
      const failureReason = failureReasonInputs[orderId] || 'Recipient unavailable';
      formattedPod = `Delivery Exception: ${failureReason}${note ? ` — ${note}` : ''}`;
    }

    try {
      await submitDeliveryUpdate(orderId, newStatus, formattedPod, {
        failureReason: newStatus === 'FAILED_ATTEMPT'
          ? failureReasonInputs[orderId] || 'Recipient unavailable'
          : undefined,
        signatureBase64: signatureInputs[orderId] || undefined,
        photoProofBase64: photoInputs[orderId] || undefined,
      });
      await loadManifests();
    } catch (err) {
      alert(err instanceof Error ? err.message : 'Update failed');
    } finally {
      setUpdatingId(null);
    }
  };

  const activeJobs = manifests.filter(
      (m) => m.deliveryStatus === 'ASSIGNED'
        || m.deliveryStatus === 'IN_TRANSIT'
        || m.deliveryStatus === 'ROUTE_UPDATED'
  );
  const completedJobs = manifests.filter(
      (m) => m.deliveryStatus === 'DELIVERED' || m.deliveryStatus === 'FAILED_ATTEMPT'
  );

  const displayedList = activeTab === 'ACTIVE' ? activeJobs : completedJobs;

  if (!authenticated) {
    return (
      <div className="min-h-screen bg-slate-950 text-slate-100 flex items-center justify-center px-6">
        <form onSubmit={handleLogin} className="w-full max-w-sm bg-slate-900 border border-slate-800 rounded-2xl p-6 shadow-2xl space-y-4">
          <div>
            <h1 className="text-xl font-bold text-white">SwiftDriver Login</h1>
            <p className="text-xs text-slate-400 mt-1">Sign in with the DRIVER role.</p>
          </div>
          <input
            type="text"
            placeholder="Username"
            value={loginUsername}
            onChange={(e) => setLoginUsername(e.target.value)}
            className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3.5 py-2.5 text-sm text-white focus:outline-none focus:border-emerald-500"
            required
          />
          <input
            type="password"
            placeholder="Password"
            value={loginPassword}
            onChange={(e) => setLoginPassword(e.target.value)}
            className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3.5 py-2.5 text-sm text-white focus:outline-none focus:border-emerald-500"
            required
          />
          {loginError && <p className="text-xs text-rose-400">{loginError}</p>}
          <button type="submit" disabled={loggingIn} className="w-full bg-emerald-600 hover:bg-emerald-500 disabled:opacity-50 text-white font-semibold py-2.5 rounded-lg text-sm">
            {loggingIn ? 'Signing in...' : 'Sign in'}
          </button>
        </form>
      </div>
    );
  }

  return (
      <div className="min-h-screen bg-slate-950 text-slate-100 flex justify-center sm:py-6">
        {/* Mobile Device Viewport Shell */}
        <div className="w-full max-w-md bg-slate-900 sm:border sm:border-slate-800 sm:rounded-3xl shadow-2xl flex flex-col overflow-hidden">
          {/* Top Mobile App Bar */}
          <header className="bg-slate-950/90 border-b border-slate-800 px-5 py-4 flex items-center justify-between sticky top-0 z-10">
            <div className="flex items-center gap-3">
              <div className="bg-emerald-500/15 border border-emerald-500/30 p-2 rounded-xl">
                <Truck className="w-5 h-5 text-emerald-400" />
              </div>
              <div>
                <h1 className="text-base font-bold text-white leading-tight">SwiftDriver</h1>
                <p className="text-[11px] text-slate-400">
                  Gateway Route <code className="text-emerald-400">:8000/api/driver</code>
                </p>
              </div>
            </div>

            <div className="flex items-center gap-2">
              <span
                  className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-full text-[11px] font-semibold border ${
                      gatewayConnected
                          ? 'bg-emerald-500/10 text-emerald-400 border-emerald-500/30'
                          : 'bg-rose-500/10 text-rose-400 border-rose-500/30'
                  }`}
              >
                <RefreshCw className={`w-3 h-3 ${gatewayConnected ? 'animate-spin' : ''}`} />
                {gatewayConnected ? 'LIVE SYNC' : 'OFFLINE'}
              </span>
              <button onClick={handleLogout} className="text-[11px] text-slate-400 hover:text-white">Logout</button>
            </div>
          </header>

          {/* Shift Telemetry Summary */}
          <div className="grid grid-cols-3 gap-2 p-4 bg-slate-900 border-b border-slate-800">
            <div className="bg-slate-950 border border-slate-800 rounded-xl p-2.5 text-center">
              <span className="block text-lg font-bold text-sky-400">{activeJobs.length}</span>
              <span className="text-[11px] text-slate-400">Active Stops</span>
            </div>
            <div className="bg-slate-950 border border-slate-800 rounded-xl p-2.5 text-center">
            <span className="block text-lg font-bold text-emerald-400">
              {manifests.filter((m) => m.deliveryStatus === 'DELIVERED').length}
            </span>
              <span className="text-[11px] text-slate-400">Delivered</span>
            </div>
            <div className="bg-slate-950 border border-slate-800 rounded-xl p-2.5 text-center">
            <span className="block text-lg font-bold text-amber-400">
              {manifests.reduce((sum, m) => sum + (Number(m.estimatedDistanceKm) || 0), 0).toFixed(1)}
            </span>
              <span className="text-[11px] text-slate-400">Total km</span>
            </div>
          </div>

          {/* Navigation Tabs */}
          <div className="flex border-b border-slate-800 bg-slate-950/50 px-4 pt-2 gap-2">
            <button
                onClick={() => setActiveTab('ACTIVE')}
                className={`flex-1 py-2.5 text-xs font-semibold border-b-2 transition cursor-pointer ${
                    activeTab === 'ACTIVE'
                        ? 'border-emerald-400 text-emerald-400'
                        : 'border-transparent text-slate-400 hover:text-slate-200'
                }`}
            >
              Route Manifest ({activeJobs.length})
            </button>
            <button
                onClick={() => setActiveTab('COMPLETED')}
                className={`flex-1 py-2.5 text-xs font-semibold border-b-2 transition cursor-pointer ${
                    activeTab === 'COMPLETED'
                        ? 'border-emerald-400 text-emerald-400'
                        : 'border-transparent text-slate-400 hover:text-slate-200'
                }`}
            >
              Completed / PoD ({completedJobs.length})
            </button>
          </div>

          {/* Route Stop Cards List */}
          <main className="flex-1 p-4 space-y-4 overflow-y-auto">
            {displayedList.length === 0 ? (
                <div className="text-center py-14 px-4">
                  <PackageCheck className="w-10 h-10 text-slate-700 mx-auto mb-3" />
                  <p className="text-sm font-medium text-slate-300">
                    {activeTab === 'ACTIVE' ? 'No pending stops on route' : 'No completed deliveries yet'}
                  </p>
                  <p className="text-xs text-slate-500 mt-1">
                    New orders routed by Cloud ROS automatically appear here in real time.
                  </p>
                </div>
            ) : (
                displayedList.map((job) => {
                  const isBusy = updatingId === job.orderId;
                  const isDelivered = job.deliveryStatus === 'DELIVERED';
                  const isFailed = job.deliveryStatus === 'FAILED_ATTEMPT';

                  return (
                      <div
                          key={job.orderId}
                          className="bg-slate-950 border border-slate-800 rounded-2xl p-4 space-y-3 shadow-md"
                      >
                        {/* Card Header: Order ID + Status Badge */}
                        <div className="flex items-center justify-between">
                          <div>
                            <span className="text-sm font-bold text-white font-mono">{job.orderId}</span>
                            <span className="ml-2 text-[11px] bg-slate-800 text-slate-300 px-2 py-0.5 rounded">
                        {job.routeId}
                      </span>
                          </div>

                          <span
                              className={`px-2.5 py-0.5 rounded-full text-[11px] font-bold border ${
                                  isDelivered
                                      ? 'bg-emerald-500/10 text-emerald-400 border-emerald-500/30'
                                      : isFailed
                                          ? 'bg-rose-500/10 text-rose-400 border-rose-500/30'
                                          : job.deliveryStatus === 'IN_TRANSIT'
                                              ? 'bg-amber-500/10 text-amber-400 border-amber-500/30'
                                              : job.deliveryStatus === 'ROUTE_UPDATED'
                                                  ? 'bg-purple-500/10 text-purple-300 border-purple-500/30'
                                                  : 'bg-sky-500/10 text-sky-400 border-sky-500/30'
                              }`}
                          >
                      {job.deliveryStatus}
                    </span>
                        </div>

                        {(job.deliveryStatus === 'ROUTE_UPDATED' || job.priorityLevel || job.rerouteReason) && (
                          <div className="rounded-xl border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-xs font-semibold text-amber-300">
                            {String(job.priorityLevel || 'URGENT').toUpperCase()}: ROUTE UPDATED
                            {job.rerouteReason ? ` — ${job.rerouteReason}` : ''}
                          </div>
                        )}

                        {/* Destination & ROS Telemetry */}
                        <div className="space-y-1.5 text-xs text-slate-300">
                          <div className="flex items-start gap-2">
                            <MapPin className="w-4 h-4 text-rose-400 shrink-0 mt-0.5" />
                            <span className="font-medium text-slate-100">{job.address}</span>
                          </div>
                          <div className="flex items-center justify-between text-[11px] text-slate-400 pt-1">
                            <span className="inline-flex items-center gap-1">
                              <UserCheck className="w-3.5 h-3.5 text-sky-400" />
                              {job.assignedDriver}
                            </span>
                            <span className="inline-flex items-center gap-1">
                              <Clock className="w-3.5 h-3.5 text-amber-400" />
                              {job.estimatedDistanceKm} km • ~{job.estimatedEtaMinutes} mins
                            </span>
                          </div>
                        </div>

                        {/* ========================================================= */}
                        {/* 2. ADD <LiveDeliveryMap /> RIGHT HERE                     */}
                        {/* ========================================================= */}
                        <LiveDeliveryMap
                            orderId={job.orderId}
                            status={job.deliveryStatus}
                            originLat={job.originLat}
                            originLng={job.originLng}
                            destLat={job.destLat}
                            destLng={job.destLng}
                            address={job.address}
                        />
                        {/* ========================================================= */}
                        {/* Latest PoD / Audit Status */}
                        <div className="bg-slate-900 border border-slate-800/80 rounded-xl px-3 py-2 text-[11px] text-slate-400">
                          <span className="text-slate-300 font-medium">Log:</span> {job.podNotes}{' '}
                          <span className="text-slate-500">({job.updatedAt})</span>
                        </div>

                        {/* Action Controls for Active Deliveries */}
                        {!isDelivered && !isFailed && (
                            <div className="pt-1 space-y-2.5 border-t border-slate-800/80">
                              <div className="grid grid-cols-2 gap-2">
                                <input
                                    type="text"
                                    placeholder="Recipient name (e.g. A. Perera)"
                                    value={recipientInputs[job.orderId] || ''}
                                    onChange={(e) =>
                                        setRecipientInputs({ ...recipientInputs, [job.orderId]: e.target.value })
                                    }
                                    className="bg-slate-900 border border-slate-700 rounded-lg px-2.5 py-1.5 text-xs text-white placeholder-slate-500 focus:outline-none focus:border-emerald-500"
                                />
                                <input
                                    type="text"
                                    placeholder="PoD / Exception note..."
                                    value={podInputs[job.orderId] || ''}
                                    onChange={(e) =>
                                        setPodInputs({ ...podInputs, [job.orderId]: e.target.value })
                                    }
                                    className="bg-slate-900 border border-slate-700 rounded-lg px-2.5 py-1.5 text-xs text-white placeholder-slate-500 focus:outline-none focus:border-emerald-500"
                                />
                              </div>

                              <select
                                  value={failureReasonInputs[job.orderId] || ''}
                                  onChange={(e) =>
                                      setFailureReasonInputs({ ...failureReasonInputs, [job.orderId]: e.target.value })
                                  }
                                  className="w-full bg-slate-900 border border-slate-700 rounded-lg px-2.5 py-1.5 text-xs text-white"
                              >
                                <option value="">Failure reason (for Issue)</option>
                                <option value="Recipient unavailable">Recipient unavailable</option>
                                <option value="Address not accessible">Address not accessible</option>
                                <option value="Payment issue">Payment issue</option>
                                <option value="Parcel damaged">Parcel damaged</option>
                              </select>

                              <div>
                                <label className="block text-[11px] text-slate-400 mb-1">Recipient signature</label>
                                <SignaturePad
                                  onChange={(value) =>
                                    setSignatureInputs({ ...signatureInputs, [job.orderId]: value })
                                  }
                                  onClear={() =>
                                    setSignatureInputs({ ...signatureInputs, [job.orderId]: '' })
                                  }
                                />
                              </div>

                              <label className="block text-[11px] text-slate-400">
                                Photo proof
                                <input
                                  type="file"
                                  accept="image/*"
                                  capture="environment"
                                  onChange={(e) => {
                                    const file = e.target.files?.[0];
                                    if (!file) return;
                                    const reader = new FileReader();
                                    reader.onload = () =>
                                      setPhotoInputs({ ...photoInputs, [job.orderId]: String(reader.result) });
                                    reader.readAsDataURL(file);
                                  }}
                                  className="mt-1 block w-full text-xs text-slate-300 file:mr-2 file:rounded-lg file:border-0 file:bg-slate-800 file:px-3 file:py-1.5 file:text-xs file:text-slate-200"
                                />
                              </label>

                              <div className="grid grid-cols-3 gap-2">
                                <button
                                    disabled={isBusy}
                                    onClick={() => handleStatusChange(job.orderId, 'IN_TRANSIT')}
                                    className="bg-amber-600 hover:bg-amber-500 disabled:opacity-50 text-white font-semibold py-2 px-2 rounded-xl text-xs flex items-center justify-center gap-1 transition cursor-pointer"
                                >
                                  <Navigation className="w-3.5 h-3.5" />
                                  En Route
                                </button>

                                <button
                                    disabled={isBusy}
                                    onClick={() => handleStatusChange(job.orderId, 'DELIVERED')}
                                    className="bg-emerald-600 hover:bg-emerald-500 disabled:opacity-50 text-white font-semibold py-2 px-2 rounded-xl text-xs flex items-center justify-center gap-1 transition cursor-pointer"
                                >
                                  <CheckCircle2 className="w-3.5 h-3.5" />
                                  Delivered
                                </button>

                                <button
                                    disabled={isBusy}
                                    onClick={() => handleStatusChange(job.orderId, 'FAILED_ATTEMPT')}
                                    className="bg-rose-600 hover:bg-rose-500 disabled:opacity-50 text-white font-semibold py-2 px-2 rounded-xl text-xs flex items-center justify-center gap-1 transition cursor-pointer"
                                >
                                  <AlertTriangle className="w-3.5 h-3.5" />
                                  Issue
                                </button>
                              </div>
                            </div>
                        )}

                        {isDelivered && (
                            <div className="flex items-center gap-1.5 text-[11px] text-emerald-400 font-medium pt-1">
                              <ShieldCheck className="w-4 h-4" />
                              Electronic Proof of Delivery synced with Client Portal
                            </div>
                        )}
                      </div>
                  );
                })
            )}
          </main>
        </div>
      </div>
  );
}