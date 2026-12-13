import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import App from './App';

vi.mock('./api/gateway', () => ({
  submitOrder: vi.fn(),
  fetchTrackedOrders: vi.fn(),
  fetchNotifications: vi.fn(),
  openTrackingStream: vi.fn(() => ({ close: vi.fn() })),
  login: vi.fn(),
}));

import { submitOrder, fetchTrackedOrders, fetchNotifications } from './api/gateway';

const mockSubmit = vi.mocked(submitOrder);
const mockFetchTracked = vi.mocked(fetchTrackedOrders);
const mockFetchNotifications = vi.mocked(fetchNotifications);

beforeEach(() => {
  sessionStorage.clear();
  sessionStorage.setItem('role', 'CLIENT');
  sessionStorage.setItem('token', 'test-token');
  sessionStorage.setItem('clientId', 'CLI-TEST');
  mockSubmit.mockReset();
  mockFetchTracked.mockReset();
  mockFetchNotifications.mockReset();
  mockFetchTracked.mockResolvedValue([]);
  mockFetchNotifications.mockResolvedValue([]);
});

describe('Client portal', () => {
  it('validates required order fields before submission', async () => {
    render(<App />);
    fireEvent.change(screen.getByLabelText('Recipient Delivery Address'), { target: { value: '' } });
    fireEvent.click(screen.getByRole('button', { name: /submit fulfillment order/i }));
    await waitFor(() => expect(mockSubmit).not.toHaveBeenCalled());
  });

  it('submits a valid order and shows success feedback', async () => {
    mockSubmit.mockResolvedValue();
    render(<App />);
    fireEvent.change(screen.getByLabelText('Order Reference ID'), { target: { value: 'SL-TEST-001' } });
    fireEvent.click(screen.getByRole('button', { name: /submit fulfillment order/i }));
    await waitFor(() => expect(mockSubmit).toHaveBeenCalledWith({
      orderId: 'SL-TEST-001',
      clientId: 'CLI-TEST',
      address: '42 Galle Face Center Road, Colombo 03',
    }));
    expect(await screen.findByText(/SL-TEST-001 dispatched/i)).toBeInTheDocument();
  });

  it('renders API submission errors', async () => {
    mockSubmit.mockRejectedValue(new Error('API unavailable'));
    render(<App />);
    fireEvent.click(screen.getByRole('button', { name: /submit fulfillment order/i }));
    expect(await screen.findByText('API unavailable')).toBeInTheDocument();
  });

  it('renders the six-stage order tracking view', async () => {
    mockFetchTracked.mockResolvedValue([{
      orderId: 'SL-TRACK-1', clientId: 'CLI-TEST', currentStage: 'DELIVERED',
      currentRank: 6, latestDetails: 'Delivered', updatedAt: '12:00', history: [],
    }]);
    render(<App />);
    for (const label of ['Order Placed', 'CMS Billed', 'WMS Picked', 'ROS Routed', 'In Transit', 'Delivered']) {
      expect((await screen.findAllByText(label)).length).toBeGreaterThan(0);
    }
  });
});
