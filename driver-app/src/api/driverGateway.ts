export const GATEWAY_BASE_URL = (import.meta.env.VITE_API_URL || 'http://localhost:8000').replace(/\/+$/, '');

export type DeliveryStatus = 'ASSIGNED' | 'IN_TRANSIT' | 'ROUTE_UPDATED' | 'DELIVERED' | 'FAILED_ATTEMPT';

export interface DriverManifest {
    orderId: string;
    clientId: string;
    address: string;
    routeId: string;
    assignedVehicle: string;
    assignedDriver: string;
    estimatedDistanceKm: number;
    estimatedEtaMinutes: number;
    deliveryStatus: DeliveryStatus;
    podNotes: string;
    updatedAt: string;
    failureReason?: string;
    signatureBase64?: string;
    photoProofBase64?: string;
    priorityLevel?: string;
    rerouteReason?: string;
    originLat?: number;
    originLng?: number;
    destLat?: number;
    destLng?: number;
}

export interface DeliveryUpdateOptions {
    failureReason?: string;
    signatureBase64?: string;
    photoProofBase64?: string;
}

export interface AuthResponse {
    token: string;
    role: string;
    username: string;
}

export function getSessionToken(): string | null {
    return sessionStorage.getItem('token')
        || sessionStorage.getItem('jwt')
        || sessionStorage.getItem('jwtToken')
        || sessionStorage.getItem('JWT')
        || sessionStorage.getItem('authToken');
}

function authenticatedHeaders(contentType = false): HeadersInit {
    const headers: Record<string, string> = {};
    const token = getSessionToken();
    if (contentType) headers['Content-Type'] = 'application/json';
    if (token) headers['Authorization'] = `Bearer ${token}`;
    return headers;
}

export async function login(username: string, password: string, role: 'CLIENT' | 'DRIVER', clientId?: string): Promise<AuthResponse> {
    const response = await fetch(`${GATEWAY_BASE_URL}/api/auth/login`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ username, password, role, ...(clientId ? { clientId } : {}) }),
    });
    const data = await response.json().catch(() => ({}));
    if (!response.ok) {
        throw new Error(data.error || `Login failed (HTTP ${response.status})`);
    }
    return data as AuthResponse;
}

// 1. Fetch active manifests -> API Gateway (:8000) -> Route & Driver Service (:8006)
export async function fetchDriverManifests(): Promise<DriverManifest[]> {
    const response = await fetch(`${GATEWAY_BASE_URL}/api/driver/manifests`, {
        headers: authenticatedHeaders(),
    });
    if (!response.ok) {
        throw new Error(`Gateway error (HTTP ${response.status})`);
    }
    return response.json();
}

// 2. Submit Status & Electronic Proof of Delivery -> API Gateway (:8000) -> Route & Driver Service (:8006)
export async function submitDeliveryUpdate(
    orderId: string,
    status: DeliveryStatus,
    podNotes: string,
    options: DeliveryUpdateOptions = {}
): Promise<DriverManifest> {
    const response = await fetch(`${GATEWAY_BASE_URL}/api/driver/manifests/${orderId}/status`, {
        method: 'POST',
        headers: authenticatedHeaders(true),
        body: JSON.stringify({ status, podNotes, ...options }),
    });

    if (!response.ok) {
        throw new Error(`Failed to update delivery status (HTTP ${response.status})`);
    }
    return response.json();
}