import React, { useEffect, useState } from 'react';
import {
  Package,
  Send,
  CheckCircle2,
  Truck,
  Warehouse,
  FileCheck,
  MapPin,
  Bell,
  AlertTriangle,
  RefreshCw,
} from 'lucide-react';
import {
  submitOrder,
  fetchTrackedOrders,
  fetchNotifications,
  openTrackingStream,
  login,
} from './api/gateway';
import type { TrackedOrder, NotificationAlert } from './api/gateway';
import { ClientTrackingMap } from './components/ClientTrackingMap';

const PIPELINE_STAGES = [
  { rank: 1, key: 'ORDER_RECEIVED', label: 'Order Placed', icon: Package },
  { rank: 2, key: 'CMS_VERIFIED', label: 'CMS Billed', icon: FileCheck },
  { rank: 3, key: 'WMS_ALLOCATED', label: 'WMS Picked', icon: Warehouse },
  { rank: 4, key: 'ROUTE_OPTIMIZED', label: 'ROS Routed', icon: MapPin },
  { rank: 5, key: 'IN_TRANSIT', label: 'In Transit', icon: Truck },
  { rank: 6, key: 'DELIVERED', label: 'Delivered', icon: CheckCircle2 },
];

function generateOrderId() {
  return `SL-2026-${Math.floor(100 + Math.random() * 900)}`;
}

export default function App() {
  const [authenticated, setAuthenticated] = useState<boolean>(() =>
    sessionStorage.getItem('role') === 'CLIENT' && Boolean(
      sessionStorage.getItem('token') || sessionStorage.getItem('jwt') ||
      sessionStorage.getItem('jwtToken') || sessionStorage.getItem('JWT') ||
      sessionStorage.getItem('authToken')
    )
  );
  const [loginUsername, setLoginUsername] = useState('');
  const [loginPassword, setLoginPassword] = useState('');
  const [loginClientId, setLoginClientId] = useState('CLI-COLOMBO-01');
  const [loggingIn, setLoggingIn] = useState(false);
  const [loginError, setLoginError] = useState<string | null>(null);

  const [orderId, setOrderId] = useState<string>(generateOrderId);
  const [clientId, setClientId] = useState<string>(
    () => sessionStorage.getItem('clientId') || 'CLI-COLOMBO-01'
  );
  const [address, setAddress] = useState<string>('42 Galle Face Center Road, Colombo 03');
  const [submitting, setSubmitting] = useState<boolean>(false);
  const [feedback, setFeedback] = useState<{ type: 'success' | 'error'; text: string } | null>(null);

  const [orders, setOrders] = useState<TrackedOrder[]>([]);
  const [notifications, setNotifications] = useState<NotificationAlert[]>([]);
  const [selectedOrderId, setSelectedOrderId] = useState<string | null>(null);

  const filterOrders = (trackedData: TrackedOrder[]) =>
    trackedData.filter((order) => order.clientId === clientId);

  const refreshData = async () => {
    try {
      const [trackedData, alertData] = await Promise.all([
        fetchTrackedOrders(),
        fetchNotifications(),
      ]);
      setOrders(filterOrders(trackedData));
      setNotifications(alertData.filter((alert) => alert.clientId === clientId));
    } catch {
      // Gateway temporarily unreachable; SSE retries and refreshes when available.
    }
  };

  useEffect(() => {
    if (!authenticated) return;

    const initialRefresh = window.setTimeout(refreshData, 0);
    const stream = openTrackingStream((event) => {
      if (event.orders) {
        setOrders(filterOrders(Object.values(event.orders)));
      } else if (event.order) {
        setOrders((current) => {
          if (event.order?.clientId !== clientId) return current;
          const next = current.filter((order) => order.orderId !== event.order?.orderId);
          return event.order ? [event.order, ...next] : next;
        });
      }

      if (event.notifications) {
        setNotifications(event.notifications.filter(
          (alert) => alert.clientId === clientId
        ));
      } else if (event.notification) {
        if (event.notification.clientId === clientId) {
          setNotifications((current) => [event.notification!, ...current]);
        }
      }
    });

    return () => {
      window.clearTimeout(initialRefresh);
      stream.close();
    };
  }, [authenticated, clientId]);

  const handleLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!loginUsername.trim() || !loginPassword.trim() || !loginClientId.trim()) return;

    setLoggingIn(true);
    setLoginError(null);
    try {
      const result = await login(loginUsername.trim(), loginPassword, 'CLIENT', loginClientId.trim());
      const keys = ['token', 'jwt', 'jwtToken', 'JWT', 'authToken'];
      keys.forEach((key) => sessionStorage.setItem(key, result.token));
      sessionStorage.setItem('role', result.role);
      sessionStorage.setItem('clientId', loginClientId.trim());
      setClientId(loginClientId.trim());
      setAuthenticated(result.role === 'CLIENT');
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
    setOrders([]);
    setNotifications([]);
  };

  const handlePlaceOrder = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!orderId.trim() || !clientId.trim() || !address.trim()) return;

    setSubmitting(true);
    setFeedback(null);
    try {
      await submitOrder({
        orderId: orderId.trim(),
        clientId: clientId.trim(),
        address: address.trim(),
      });
      setFeedback({
        type: 'success',
        text: `Order ${orderId} dispatched to API Gateway (:8000) for fulfillment.`,
      });
      setSelectedOrderId(orderId.trim());
      setOrderId(generateOrderId());
      setTimeout(refreshData, 600);
    } catch (err) {
      setFeedback({
        type: 'error',
        text: err instanceof Error ? err.message : 'Failed to connect to API Gateway (:8000)',
      });
    } finally {
      setSubmitting(false);
    }
  };

  if (!authenticated) {
    return (
      <div className="min-h-screen bg-slate-950 text-slate-100 flex items-center justify-center px-6">
        <form onSubmit={handleLogin} className="w-full max-w-sm bg-slate-900 border border-slate-800 rounded-2xl p-6 shadow-2xl space-y-4">
          <div>
            <h1 className="text-xl font-bold text-white">Client Portal Login</h1>
            <p className="text-xs text-slate-400 mt-1">Sign in with the CLIENT role.</p>
          </div>
          <input
            type="text"
            placeholder="Username"
            value={loginUsername}
            onChange={(e) => setLoginUsername(e.target.value)}
            className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3.5 py-2.5 text-sm text-white focus:outline-none focus:border-sky-500"
            required
          />
          <input
            type="password"
            placeholder="Password"
            value={loginPassword}
            onChange={(e) => setLoginPassword(e.target.value)}
            className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3.5 py-2.5 text-sm text-white focus:outline-none focus:border-sky-500"
            required
          />
          <input
            type="text"
            placeholder="Client ID"
            value={loginClientId}
            onChange={(e) => setLoginClientId(e.target.value)}
            className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3.5 py-2.5 text-sm text-white focus:outline-none focus:border-sky-500"
            required
          />
          {loginError && <p className="text-xs text-rose-400">{loginError}</p>}
          <button type="submit" disabled={loggingIn} className="w-full bg-sky-600 hover:bg-sky-500 disabled:opacity-50 text-white font-semibold py-2.5 rounded-lg text-sm">
            {loggingIn ? 'Signing in...' : 'Sign in'}
          </button>
        </form>
      </div>
    );
  }

  return (
      <div className="min-h-screen bg-slate-950 text-slate-100">
        {/* Top Navigation Bar */}
        <header className="border-b border-slate-800 bg-slate-900/80 backdrop-blur sticky top-0 z-10">
          <div className="max-w-7xl mx-auto px-6 py-4 flex items-center justify-between">
            <div className="flex items-center gap-3">
              <div className="bg-sky-500/10 border border-sky-500/30 p-2 rounded-lg">
                <Package className="w-6 h-6 text-sky-400" />
              </div>
              <div>
                <h1 className="text-lg font-bold tracking-tight text-white">
                  SwiftLogistics Client Portal
                </h1>
                <p className="text-xs text-slate-400">
                  Connected via Spring Cloud API Gateway (<code className="text-sky-400">:8000</code>)
                </p>
              </div>
            </div>

            <div className="flex items-center gap-2">
              <div className="flex items-center gap-2 text-xs bg-emerald-500/10 text-emerald-400 border border-emerald-500/30 px-3 py-1.5 rounded-full font-medium">
               <RefreshCw className="w-3.5 h-3.5" />
               Live SSE Tracking
              </div>
              <button onClick={handleLogout} className="text-xs text-slate-400 hover:text-white px-2 py-1">Logout</button>
            </div>
          </div>
        </header>

        <main className="max-w-7xl mx-auto px-6 py-8 grid grid-cols-1 lg:grid-cols-12 gap-8">
          {/* Left Column: Submit New Fulfillment Order */}
          <section className="lg:col-span-4 space-y-6">
            <div className="bg-slate-900 border border-slate-800 rounded-xl p-6 shadow-xl">
              <h2 className="text-base font-semibold text-white mb-1">Create Delivery Order</h2>
              <p className="text-xs text-slate-400 mb-5">
                Triggers CMS billing, WMS warehouse picking, and Cloud ROS routing asynchronously.
              </p>

              <form onSubmit={handlePlaceOrder} className="space-y-4">
                <div>
                  <label htmlFor="order-reference" className="block text-xs font-medium text-slate-300 mb-1.5">
                    Order Reference ID
                  </label>
                  <input
                      id="order-reference"
                      type="text"
                      value={orderId}
                      onChange={(e) => setOrderId(e.target.value)}
                      className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3.5 py-2 text-sm text-white focus:outline-none focus:border-sky-500"
                      required
                  />
                </div>

                <div>
                  <label htmlFor="corporate-client-id" className="block text-xs font-medium text-slate-300 mb-1.5">
                    Corporate Client ID
                  </label>
                  <input
                      id="corporate-client-id"
                      type="text"
                      value={clientId}
                      readOnly
                      className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3.5 py-2 text-sm text-slate-300"
                      required
                  />
                </div>

                <div>
                  <label htmlFor="delivery-address" className="block text-xs font-medium text-slate-300 mb-1.5">
                    Recipient Delivery Address
                  </label>
                  <textarea
                      id="delivery-address"
                      rows={3}
                      value={address}
                      onChange={(e) => setAddress(e.target.value)}
                      className="w-full bg-slate-950 border border-slate-700 rounded-lg px-3.5 py-2 text-sm text-white focus:outline-none focus:border-sky-500"
                      required
                  />
                </div>

                <button
                    type="submit"
                    disabled={submitting}
                    className="w-full bg-sky-600 hover:bg-sky-500 disabled:opacity-50 text-white font-semibold py-2.5 px-4 rounded-lg text-sm flex items-center justify-center gap-2 transition cursor-pointer"
                >
                  <Send className="w-4 h-4" />
                  {submitting ? 'Dispatching Order...' : 'Submit Fulfillment Order'}
                </button>
              </form>

              {feedback && (
                  <div
                      className={`mt-4 p-3 rounded-lg text-xs border ${
                          feedback.type === 'success'
                              ? 'bg-emerald-950/60 border-emerald-700 text-emerald-300'
                              : 'bg-rose-950/60 border-rose-700 text-rose-300'
                      }`}
                  >
                    {feedback.text}
                  </div>
              )}
            </div>

            {/* Customer Notification Log */}
            <div className="bg-slate-900 border border-slate-800 rounded-xl p-6 shadow-xl">
              <div className="flex items-center gap-2 mb-4">
                <Bell className="w-4 h-4 text-purple-400" />
                <h2 className="text-base font-semibold text-white">Customer Alerts (SMS / Email)</h2>
              </div>

              {notifications.length === 0 ? (
                  <p className="text-xs text-slate-500 text-center py-6">
                    No customer notifications emitted yet.
                  </p>
              ) : (
                  <div className="space-y-2.5 max-h-80 overflow-y-auto pr-1">
                    {notifications.slice(0, 12).map((alert, idx) => (
                        <div
                            key={idx}
                            className="bg-slate-950 border-l-2 border-purple-500 p-3 rounded-r-lg text-xs"
                        >
                          <div className="flex justify-between text-[11px] text-slate-400 mb-1">
                            <span className="font-semibold text-purple-300">{alert.stage}</span>
                            <span>{alert.timestamp}</span>
                          </div>
                          <p className="text-slate-200 leading-relaxed">{alert.message}</p>
                        </div>
                    ))}
                  </div>
              )}
            </div>
          </section>

          {/* Right Column: Live Order Tracking Timeline */}
          <section className="lg:col-span-8 space-y-4">
            <div className="flex items-center justify-between">
              <h2 className="text-base font-semibold text-white">
                Active Shipments ({orders.length})
              </h2>
              <span className="text-xs text-slate-400">
              Click any shipment card to inspect full audit log
            </span>
            </div>

            {orders.length === 0 ? (
                <div className="bg-slate-900 border border-slate-800 rounded-xl p-12 text-center">
                  <Package className="w-10 h-10 text-slate-600 mx-auto mb-3" />
                  <p className="text-sm text-slate-300 font-medium">No shipments tracked yet</p>
                  <p className="text-xs text-slate-500 mt-1">
                    Submit an order on the left to watch it traverse CMS, WMS, ROS, and Driver delivery.
                  </p>
                </div>
            ) : (
                orders.map((order) => {
                  const isFailed = order.currentStage === 'FAILED_ATTEMPT';
                  const isExpanded = selectedOrderId === order.orderId;

                  return (
                      <div
                          key={order.orderId}
                          onClick={() => setSelectedOrderId(isExpanded ? null : order.orderId)}
                          className="bg-slate-900 border border-slate-800 hover:border-slate-700 rounded-xl p-5 transition cursor-pointer shadow-lg"
                      >
                        <div className="flex flex-wrap items-center justify-between gap-2 mb-4">
                          <div>
                            <div className="flex items-center gap-2.5">
                        <span className="text-base font-bold text-sky-400 font-mono">
                          {order.orderId}
                        </span>
                              <span className="text-xs bg-slate-800 text-slate-300 px-2.5 py-0.5 rounded">
                          {order.clientId}
                        </span>
                            </div>
                            <p className="text-xs text-slate-400 mt-1">{order.latestDetails}</p>
                          </div>

                          <div className="text-right">
                      <span
                          className={`inline-flex items-center gap-1.5 px-3 py-1 rounded-full text-xs font-bold border ${
                              isFailed
                                  ? 'bg-rose-500/10 text-rose-400 border-rose-500/40'
                                  : order.currentRank === 6
                                      ? 'bg-emerald-500/10 text-emerald-400 border-emerald-500/40'
                                      : 'bg-sky-500/10 text-sky-300 border-sky-500/40'
                          }`}
                      >
                        {isFailed && <AlertTriangle className="w-3.5 h-3.5" />}
                        {order.currentStage}
                      </span>
                            <p className="text-[11px] text-slate-500 mt-1">Updated: {order.updatedAt}</p>
                          </div>
                        </div>

                        {/* 6-Stage Visual Stepper */}
                        <div className="grid grid-cols-6 gap-2 pt-2">
                          {PIPELINE_STAGES.map((step) => {
                            const Icon = step.icon;
                            const reached = (order.currentRank || 1) >= step.rank;
                            return (
                                <div key={step.key} className="flex flex-col items-center text-center">
                                  <div
                                      className={`w-8 h-8 rounded-full flex items-center justify-center border mb-1.5 ${
                                          reached
                                              ? isFailed && step.rank === 6
                                                  ? 'bg-rose-500/20 border-rose-500 text-rose-400'
                                                  : 'bg-sky-500/20 border-sky-400 text-sky-300'
                                              : 'bg-slate-950 border-slate-800 text-slate-600'
                                      }`}
                                  >
                                    <Icon className="w-4 h-4" />
                                  </div>
                                  <span
                                      className={`text-[11px] font-medium ${
                                          reached ? 'text-slate-200' : 'text-slate-600'
                                      }`}
                                  >
                            {step.label}
                          </span>
                                </div>
                            );
                          })}
                        </div>
                        {/* Live Customer Map once Route is Optimized (Rank >= 4) */}
                        {(order.currentRank || 1) >= 4 && (
                            <ClientTrackingMap
                                orderId={order.orderId}
                                stage={order.currentStage}
                                originLat={order.originLat}
                                originLng={order.originLng}
                                destLat={order.destLat}
                                destLng={order.destLng}
                                currentLat={order.currentLat}
                                currentLng={order.currentLng}
                                assignedDriver={order.assignedDriver}
                                assignedVehicle={order.assignedVehicle}
                            />
                        )}
                        {/* Expandable Stage Audit History */}
                        {isExpanded && order.history && order.history.length > 0 && (
                            <div className="mt-4 pt-4 border-t border-slate-800 space-y-2">
                              <p className="text-xs font-semibold text-slate-400 uppercase tracking-wider">
                                Event Audit Trail
                              </p>
                              {order.history.map((h, i) => (
                                  <div
                                      key={i}
                                      className="flex items-start justify-between text-xs bg-slate-950 px-3 py-2 rounded-lg"
                                  >
                                    <div>
                                      <span className="font-semibold text-sky-400 mr-2">[{h.stage}]</span>
                                      <span className="text-slate-300">{h.details}</span>
                                    </div>
                                    <span className="text-slate-500 font-mono text-[11px] shrink-0 ml-4">
                            {h.timestamp}
                          </span>
                                  </div>
                              ))}
                            </div>
                        )}
                      </div>
                  );
                })
            )}
          </section>
        </main>
      </div>
  );
}