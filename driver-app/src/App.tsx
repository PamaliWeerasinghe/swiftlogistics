import { useEffect, useState } from 'react';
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
} from './api/driverGateway';
import type { DriverManifest, DeliveryStatus } from './api/driverGateway';
import { LiveDeliveryMap } from './components/LiveDeliveryMap';

export default function App() {
  const [manifests, setManifests] = useState<DriverManifest[]>([]);
  const [activeTab, setActiveTab] = useState<'ACTIVE' | 'COMPLETED'>('ACTIVE');
  const [podInputs, setPodInputs] = useState<Record<string, string>>({});
  const [recipientInputs, setRecipientInputs] = useState<Record<string, string>>({});
  const [updatingId, setUpdatingId] = useState<string | null>(null);
  const [gatewayConnected, setGatewayConnected] = useState<boolean>(true);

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
    loadManifests();
    const interval = setInterval(loadManifests, 2000);
    return () => clearInterval(interval);
  }, []);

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
      formattedPod = `Delivery Exception: ${note || 'Recipient unavailable at address'}`;
    }

    try {
      await submitDeliveryUpdate(orderId, newStatus, formattedPod);
      await loadManifests();
    } catch (err) {
      alert(err instanceof Error ? err.message : 'Update failed');
    } finally {
      setUpdatingId(null);
    }
  };

  const activeJobs = manifests.filter(
      (m) => m.deliveryStatus === 'ASSIGNED' || m.deliveryStatus === 'IN_TRANSIT'
  );
  const completedJobs = manifests.filter(
      (m) => m.deliveryStatus === 'DELIVERED' || m.deliveryStatus === 'FAILED_ATTEMPT'
  );

  const displayedList = activeTab === 'ACTIVE' ? activeJobs : completedJobs;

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
                                              : 'bg-sky-500/10 text-sky-400 border-sky-500/30'
                              }`}
                          >
                      {job.deliveryStatus}
                    </span>
                        </div>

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