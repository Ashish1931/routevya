import { apiGet } from './apiClient';
import type { HealthResponse } from '../types/health';

export function fetchSystemHealth(signal?: AbortSignal): Promise<HealthResponse> {
  return apiGet<HealthResponse>('/health', signal);
}
