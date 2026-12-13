import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import App from './App';

vi.mock('./api/driverGateway', () => ({
  fetchDriverManifests: vi.fn(),
  submitDeliveryUpdate: vi.fn(),
  login: vi.fn(),
}));

import { fetchDriverManifests, submitDeliveryUpdate } from './api/driverGateway';

const mockFetch = vi.mocked(fetchDriverManifests);
const mockUpdate = vi.mocked(submitDeliveryUpdate);

const manifest = {
  orderId: 'SL-DRV-001', clientId: 'CLI-TEST', address: '42 Galle Road',
  routeId: 'RT-001', assignedVehicle: 'VAN-CMB-01', assignedDriver: 'DRV-101',
  estimatedDistanceKm: 5, estimatedEtaMinutes: 15, deliveryStatus: 'ASSIGNED' as const,
  podNotes: 'Awaiting pickup', updatedAt: '12:00',
};

beforeEach(() => {
  sessionStorage.clear();
  sessionStorage.setItem('role', 'DRIVER');
  sessionStorage.setItem('token', 'test-token');
  mockFetch.mockReset();
  mockUpdate.mockReset();
  mockFetch.mockResolvedValue([manifest]);
  mockUpdate.mockResolvedValue(manifest);
});

describe('Driver app', () => {
  it('renders the delivery manifest and address', async () => {
    render(<App />);
    expect(await screen.findByText('SL-DRV-001')).toBeInTheDocument();
    expect(screen.getByText(/42 Galle Road/i)).toBeInTheDocument();
    expect(screen.getByText(/DRV-101/i)).toBeInTheDocument();
  });

  it('submits IN_TRANSIT, DELIVERED, and FAILED_ATTEMPT status updates', async () => {
    render(<App />);
    await screen.findByText('SL-DRV-001');

    fireEvent.click(screen.getByRole('button', { name: 'En Route' }));
    await waitFor(() => expect(mockUpdate).toHaveBeenCalledWith(
      'SL-DRV-001', 'IN_TRANSIT', expect.any(String), expect.any(Object)));

    fireEvent.click(screen.getAllByRole('button', { name: 'Delivered' })[0]);
    await waitFor(() => expect(mockUpdate).toHaveBeenCalledWith(
      'SL-DRV-001', 'DELIVERED', expect.any(String), expect.any(Object)));

    fireEvent.click(screen.getByRole('button', { name: 'Issue' }));
    await waitFor(() => expect(mockUpdate).toHaveBeenCalledWith(
      'SL-DRV-001', 'FAILED_ATTEMPT', expect.stringContaining('Recipient unavailable'),
      expect.objectContaining({ failureReason: 'Recipient unavailable' })));
  });

  it('captures electronic proof-of-delivery recipient and pod notes', async () => {
    render(<App />);
    await screen.findAllByText('SL-DRV-001');
    fireEvent.change(screen.getByPlaceholderText(/Recipient name/i), { target: { value: 'A. Perera' } });
    fireEvent.click(screen.getAllByRole('button', { name: 'Delivered' })[0]);
    await waitFor(() => expect(mockUpdate).toHaveBeenCalledWith(
      'SL-DRV-001', 'DELIVERED', expect.stringContaining('A. Perera'),
      expect.objectContaining({ failureReason: undefined })));
  });
});
