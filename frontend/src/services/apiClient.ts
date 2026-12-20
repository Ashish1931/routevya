const DEFAULT_API_BASE_URL = '/api/v1';

export const API_BASE_URL = (
  import.meta.env.VITE_API_BASE_URL || DEFAULT_API_BASE_URL
).replace(/\/+$/, '');

export class ApiError extends Error {
  readonly status: number;

  constructor(message: string, status: number) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
  }
}

export async function apiGet<T>(path: string, signal?: AbortSignal): Promise<T> {
  const normalizedPath = path.startsWith('/') ? path : `/${path}`;
  const response = await fetch(`${API_BASE_URL}${normalizedPath}`, {
    method: 'GET',
    headers: { Accept: 'application/json' },
    signal,
  });

  const body = (await response.json().catch(() => null)) as T | null;

  if (!response.ok) {
    // Health endpoint returns JSON body even on 503 so callers can inspect status.
    if (body && normalizedPath === '/health') {
      return body;
    }
    throw new ApiError(`Request failed with status ${response.status}`, response.status);
  }

  if (body === null) {
    throw new ApiError('Empty response received from server', response.status);
  }

  return body;
}
